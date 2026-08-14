import { spawn, spawnSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { existsSync, mkdtempSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs'
import { createServer } from 'node:net'
import { tmpdir } from 'node:os'
import { join, resolve } from 'node:path'

const workspaceRoot = resolve(import.meta.dirname, '..')
const javaSourceRoot = resolve(workspaceRoot, 'api', 'src', 'main', 'java')
const protectedDatabasePath = resolve(workspaceRoot, 'api', 'database', 'sqlite', 'media_center.db')
const temporaryRoot = mkdtempSync(join(tmpdir(), 'sasee-nmc-v1-smoke-'))
const classesDirectory = join(temporaryRoot, 'classes')
const temporaryDatabasePath = join(temporaryRoot, 'media_center-smoke.db')
const serverLog = []

let backendProcess = null
let port = 0
let baseUrl = ''

function assert(condition, message) {
  if (!condition) throw new Error(message)
}

function step(message) {
  console.log(`\n[V1] ${message}`)
}

function collectJavaFiles(directory) {
  return readdirSync(directory, { withFileTypes: true }).flatMap((entry) => {
    const path = join(directory, entry.name)
    if (entry.isDirectory()) return collectJavaFiles(path)
    return entry.isFile() && entry.name.endsWith('.java') ? [path] : []
  })
}

async function allocateTemporaryPort() {
  return new Promise((resolvePromise, rejectPromise) => {
    const probe = createServer()
    probe.once('error', rejectPromise)
    probe.listen({ host: '127.0.0.1', port: 0 }, () => {
      const address = probe.address()
      assert(address && typeof address === 'object', '无法获取临时测试端口。')
      probe.close((error) => {
        if (error) rejectPromise(error)
        else resolvePromise(address.port)
      })
    })
  })
}

function compileBackend() {
  mkdirSync(classesDirectory, { recursive: true })
  const javaFiles = collectJavaFiles(javaSourceRoot)
  assert(javaFiles.length > 0, '未找到 Java 后端源码。')
  const result = spawnSync('javac', ['--release', '21', '-d', classesDirectory, ...javaFiles], {
    cwd: workspaceRoot,
    encoding: 'utf8',
  })
  if (result.status !== 0) throw new Error(`后端编译失败：\n${result.stdout}${result.stderr}`)
}

function rememberServerOutput(chunk) {
  serverLog.push(String(chunk))
  if (serverLog.length > 100) serverLog.shift()
}

async function startBackend(databasePath = temporaryDatabasePath) {
  serverLog.length = 0
  backendProcess = spawn('java', ['-cp', classesDirectory, 'org.sasee.nmc.MediaCenterApplication'], {
    cwd: workspaceRoot,
    env: {
      ...process.env,
      SASEE_NMC_DB_PATH: databasePath,
      SASEE_NMC_PORT: String(port),
    },
    stdio: ['ignore', 'pipe', 'pipe'],
  })

  let resolveOwnReady
  let startupComplete = false
  const ownReady = new Promise((resolvePromise) => {
    resolveOwnReady = resolvePromise
  })
  backendProcess.stdout.on('data', (chunk) => {
    rememberServerOutput(chunk)
    if (String(chunk).includes('Media Center API is running')) resolveOwnReady()
  })
  backendProcess.stderr.on('data', rememberServerOutput)
  const earlyExit = new Promise((_, rejectPromise) => {
    backendProcess.once('exit', (code, signal) => {
      if (!startupComplete) {
        rejectPromise(new Error(`后端在就绪前退出（code=${code}, signal=${signal}）。\n${serverLog.join('')}`))
      }
    })
  })
  let startupTimer
  const startupTimeout = new Promise((_, rejectPromise) => {
    startupTimer = setTimeout(
      () => rejectPromise(new Error(`等待后端自身启动信号超时。\n${serverLog.join('')}`)),
      20_000,
    )
  })
  try {
    await Promise.race([ownReady, earlyExit, startupTimeout])
    startupComplete = true
  } finally {
    clearTimeout(startupTimer)
  }

  assert(serverLog.join('').includes(`:${port}`), `后端未监听要求的临时端口 ${port}。\n${serverLog.join('')}`)
  assert(existsSync(databasePath), '后端启动后未生成指定的临时 SQLite 数据库。')
  const deadline = Date.now() + 20_000
  while (Date.now() < deadline) {
    try {
      const response = await fetch(`${baseUrl}/api/settings/workflow-states`)
      if (response.ok) return
    } catch {
      // SQLite 仍在初始化，继续短轮询。
    }
    await new Promise((resolvePromise) => setTimeout(resolvePromise, 100))
  }
  throw new Error(`等待后端启动超时。\n${serverLog.join('')}`)
}

async function stopBackend() {
  const processToStop = backendProcess
  backendProcess = null
  if (!processToStop || processToStop.exitCode !== null) return
  const exited = new Promise((resolvePromise) => processToStop.once('exit', resolvePromise))
  processToStop.kill('SIGTERM')
  const graceful = await Promise.race([
    exited.then(() => true),
    new Promise((resolvePromise) => setTimeout(() => resolvePromise(false), 3_000)),
  ])
  if (!graceful && processToStop.exitCode === null) {
    processToStop.kill('SIGKILL')
    await exited
  }
}

async function request(path, { method = 'GET', body, rawBody, headers } = {}) {
  const hasRawBody = rawBody !== undefined
  const requestBody = hasRawBody ? rawBody : (body === undefined ? undefined : JSON.stringify(body))
  const response = await fetch(`${baseUrl}${path}`, {
    method,
    headers: headers ?? (body === undefined ? undefined : { 'Content-Type': 'application/json' }),
    body: requestBody,
  })
  const raw = await response.text()
  let payload
  try {
    payload = JSON.parse(raw)
  } catch {
    throw new Error(`${method} ${path} 返回了非 JSON 内容（HTTP ${response.status}）：${raw}`)
  }
  return { status: response.status, payload }
}

async function expectSuccess(path, options) {
  const result = await request(path, options)
  const method = options?.method ?? 'GET'
  assert(result.status === 200, `${method} ${path} 应返回 200，实际为 ${result.status}：${JSON.stringify(result.payload)}`)
  assert(result.payload?.success === true, `${method} ${path} 应成功：${JSON.stringify(result.payload)}`)
  return result.payload.data
}

async function expectFailure(path, options, expectedStatus) {
  const result = await request(path, options)
  const method = options?.method ?? 'GET'
  assert(result.status === expectedStatus, `${method} ${path} 应返回 ${expectedStatus}，实际为 ${result.status}：${JSON.stringify(result.payload)}`)
  assert(result.payload?.success === false, `${method} ${path} 应返回失败业务响应：${JSON.stringify(result.payload)}`)
  assert(result.payload?.data?.message, `${method} ${path} 的失败响应应包含 message。`)
  return result.payload.data
}

async function requestCsv(path) {
  const response = await fetch(`${baseUrl}${path}`)
  const bytes = new Uint8Array(await response.arrayBuffer())
  return {
    status: response.status,
    headers: response.headers,
    bytes,
    text: new TextDecoder('utf-8').decode(bytes),
  }
}

function parseCsv(source) {
  const rows = []
  let row = []
  let cell = ''
  let quoted = false
  let index = source.startsWith('\uFEFF') ? 1 : 0
  while (index < source.length) {
    const current = source[index]
    if (quoted) {
      if (current === '"' && source[index + 1] === '"') {
        cell += '"'
        index += 2
        continue
      }
      if (current === '"') {
        quoted = false
        index += 1
        continue
      }
      cell += current
      index += 1
      continue
    }
    if (current === '"') {
      quoted = true
    } else if (current === ',') {
      row.push(cell)
      cell = ''
    } else if (current === '\r' && source[index + 1] === '\n') {
      row.push(cell)
      rows.push(row)
      row = []
      cell = ''
      index += 1
    } else if (current === '\n') {
      row.push(cell)
      rows.push(row)
      row = []
      cell = ''
    } else {
      cell += current
    }
    index += 1
  }
  if (cell || row.length) {
    row.push(cell)
    rows.push(row)
  }
  return rows
}

function findUser(bootstrap, studentNo, role) {
  const user = bootstrap.users.find((candidate) => candidate.studentNo === studentNo)
  assert(user, `bootstrap 中缺少真实账号 ${studentNo}。`)
  assert(user.role === role, `${studentNo} 的身份应为 ${role}，实际为 ${user.role}。`)
  return user
}

function runTemporarySql(sql, databasePath = temporaryDatabasePath) {
  const resolvedDatabase = resolve(databasePath)
  assert(
    resolvedDatabase.startsWith(`${resolve(temporaryRoot)}/`) && resolvedDatabase !== protectedDatabasePath,
    '拒绝对非临时数据库执行冒烟测试 SQL。',
  )
  const result = spawnSync('sqlite3', [resolvedDatabase, sql], { cwd: workspaceRoot, encoding: 'utf8' })
  if (result.status !== 0) throw new Error(`临时数据库 SQL 执行失败：\n${result.stdout}${result.stderr}`)
  return result.stdout.trim()
}

function xmlEscape(value) {
  return String(value)
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&apos;')
}

function createPersonnelWorkbook(name, rows, { headers, sheetName = '工作人员名单', formattedBlankRow = 201 } = {}) {
  const workbookRoot = join(temporaryRoot, `xlsx-${name}`)
  const outputPath = join(temporaryRoot, `${name}.xlsx`)
  const relationshipDirectory = join(workbookRoot, '_rels')
  const xlRelationshipDirectory = join(workbookRoot, 'xl', '_rels')
  const worksheetDirectory = join(workbookRoot, 'xl', 'worksheets')
  mkdirSync(relationshipDirectory, { recursive: true })
  mkdirSync(xlRelationshipDirectory, { recursive: true })
  mkdirSync(worksheetDirectory, { recursive: true })

  const workbookHeaders = headers ?? ['姓名', '学号', '性别', '联系方式', '微信号', '志愿者编号', '部门', '组别一', '组别二']
  const allRows = [workbookHeaders, ...rows]
  const worksheetRows = allRows.map((row, rowIndex) => {
    const rowNumber = rowIndex + 1
    const cells = row.map((value, columnIndex) => {
      if (value === undefined || value === null || value === '') return ''
      const reference = `${String.fromCharCode(65 + columnIndex)}${rowNumber}`
      return `<c r="${reference}" t="inlineStr"><is><t xml:space="preserve">${xmlEscape(value)}</t></is></c>`
    }).join('')
    return `<row r="${rowNumber}">${cells}</row>`
  })
  if (formattedBlankRow && formattedBlankRow > allRows.length) {
    worksheetRows.push(`<row r="${formattedBlankRow}"><c r="A${formattedBlankRow}"/></row>`)
  }

  writeFileSync(join(workbookRoot, '[Content_Types].xml'), `<?xml version="1.0" encoding="UTF-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>`)
  writeFileSync(join(relationshipDirectory, '.rels'), `<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>`)
  writeFileSync(join(workbookRoot, 'xl', 'workbook.xml'), `<?xml version="1.0" encoding="UTF-8"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
 xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets><sheet name="${xmlEscape(sheetName)}" sheetId="1" r:id="rId1"/></sheets>
</workbook>`)
  writeFileSync(join(xlRelationshipDirectory, 'workbook.xml.rels'), `<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
</Relationships>`)
  writeFileSync(join(worksheetDirectory, 'sheet1.xml'), `<?xml version="1.0" encoding="UTF-8"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <sheetData>${worksheetRows.join('')}</sheetData>
</worksheet>`)

  const archive = spawnSync('jar', ['--create', '--file', outputPath, '-C', workbookRoot, '.'], {
    cwd: workspaceRoot,
    encoding: 'utf8',
  })
  if (archive.status !== 0) throw new Error(`创建测试 xlsx 失败：\n${archive.stdout}${archive.stderr}`)
  return outputPath
}

function personnelDatabaseSignature() {
  return createHash('sha256').update(readFileSync(temporaryDatabasePath)).digest('hex')
}

async function expectRejectedPersonnelImport(operatorId, workbookBytes, expectedStatus) {
  const before = personnelDatabaseSignature()
  const failure = await expectFailure(`/api/organizations/personnel/import?operatorId=${operatorId}`, {
    method: 'POST',
    rawBody: workbookBytes,
    headers: { 'Content-Type': 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' },
  }, expectedStatus)
  assert(personnelDatabaseSignature() === before, `失败的人员名册导入不应修改数据库：${failure.message}`)
  return failure
}

function localDateTime(offsetHours = 0) {
  const value = new Date(Date.now() + offsetHours * 60 * 60 * 1000)
  const pad = (part) => String(part).padStart(2, '0')
  return `${value.getFullYear()}-${pad(value.getMonth() + 1)}-${pad(value.getDate())} ` +
    `${pad(value.getHours())}:${pad(value.getMinutes())}`
}

function localDate(offsetDays = 0) {
  const value = new Date(Date.now() + offsetDays * 24 * 60 * 60 * 1000)
  const pad = (part) => String(part).padStart(2, '0')
  return `${value.getFullYear()}-${pad(value.getMonth() + 1)}-${pad(value.getDate())}`
}

function assertNumberNear(actual, expected, message) {
  assert(
    typeof actual === 'number' && Math.abs(actual - expected) < 0.001,
    `${message}（期望 ${expected}，实际 ${actual}）。`,
  )
}

function performanceItem(reports, userId) {
  const item = reports.performanceItems?.find((candidate) => candidate.userId === userId)
  assert(item, `绩效报表中缺少用户 ${userId}。`)
  return item
}

async function runSmokeTest() {
  assert(temporaryDatabasePath !== protectedDatabasePath, '测试数据库路径意外指向正式维护数据库。')
  port = await allocateTemporaryPort()
  baseUrl = `http://127.0.0.1:${port}`

  step('使用临时目录编译后端（不写入 api/out）')
  compileBackend()

  step('验证旧 users 表自动补充志愿者编号列与唯一索引')
  const legacyDatabasePath = join(temporaryRoot, 'media-center-legacy.db')
  runTemporarySql(`
    CREATE TABLE users (
      id INTEGER PRIMARY KEY,
      name TEXT NOT NULL,
      student_no TEXT NOT NULL UNIQUE,
      login_name TEXT NOT NULL UNIQUE,
      password_hash TEXT NOT NULL,
      phone TEXT NOT NULL,
      role TEXT NOT NULL,
      post_name TEXT NOT NULL,
      identity_tag TEXT NOT NULL DEFAULT '',
      organization TEXT NOT NULL,
      status TEXT NOT NULL DEFAULT 'ACTIVE'
    );
    INSERT INTO users (
      id,name,student_no,login_name,password_hash,phone,role,post_name,identity_tag,organization,status
    ) VALUES (
      1,'旧库辅导员','ZY2403127','ZY2403127',
      '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92',
      '','COUNSELOR','辅导员','辅导员','学院学生工作','ACTIVE'
    );
  `, legacyDatabasePath)
  await startBackend(legacyDatabasePath)
  await expectSuccess('/api/dashboard/bootstrap')
  assert(
    runTemporarySql("SELECT COUNT(*) FROM pragma_table_info('users') WHERE name='volunteer_no';", legacyDatabasePath) === '1',
    '旧库启动后未补充 volunteer_no 列。',
  )
  assert(
    runTemporarySql("SELECT COUNT(*) FROM pragma_index_list('users') WHERE name='idx_users_volunteer_no_nonempty' AND [unique]=1;", legacyDatabasePath) === '1',
    '旧库启动后未创建志愿者编号唯一索引。',
  )
  await stopBackend()

  step(`启动随机端口隔离后端，数据库：${temporaryDatabasePath}`)
  await startBackend()

  step('仅向临时数据库补充同组织和异组织测试工作组')
  const temporaryGroupName = 'V1 临时跨组'
  const crossOrganizationGroupName = 'V1 临时异组织组'
  runTemporarySql(`INSERT INTO work_groups(id,name,organization) VALUES(99,'${temporaryGroupName}','本科学生会');`)
  runTemporarySql(`INSERT INTO work_groups(id,name,organization) VALUES(100,'${crossOrganizationGroupName}','研究生会');`)

  step('验证错误密码、两名辅导员与四十名学生账号登录')
  const invalidLogin = await expectSuccess('/api/auth/login', {
    method: 'POST',
    body: { account: '23373297', password: '错误密码' },
  })
  assert(invalidLogin.success === false && invalidLogin.user === null, '错误密码必须登录失败且不能返回用户。')
  const rosterAccounts = [
    ['22374245', 'MINISTER'],
    ['23373297', 'MINISTER'],
    ['23373005', 'MINISTER'],
    ['23373305', 'MINISTER'],
    ['24371504', 'CORE_MEMBER'],
    ['22241015', 'CORE_MEMBER'],
    ['24371293', 'CORE_MEMBER'],
    ['24371194', 'CORE_MEMBER'],
    ['24373437', 'LEADER'],
    ['24371023', 'CORE_MEMBER'],
    ['24371137', 'LEADER'],
    ['24373346', 'CORE_MEMBER'],
    ['24373009', 'CORE_MEMBER'],
    ['24373306', 'LEADER'],
    ['24371477', 'CORE_MEMBER'],
    ['23371080', 'LEADER'],
    ['23371027', 'CORE_MEMBER'],
    ['23373451', 'CORE_MEMBER'],
    ['24373402', 'CORE_MEMBER'],
    ['24373032', 'CORE_MEMBER'],
    ['24373082', 'CORE_MEMBER'],
    ['23371393', 'CORE_MEMBER'],
    ['24371375', 'CORE_MEMBER'],
    ['24371265', 'CORE_MEMBER'],
    ['24373036', 'CORE_MEMBER'],
    ['24374351', 'CORE_MEMBER'],
    ['24373480', 'LEADER'],
    ['24371095', 'CORE_MEMBER'],
    ['24375083', 'CORE_MEMBER'],
    ['24371039', 'CORE_MEMBER'],
    ['22371572', 'CORE_MEMBER'],
    ['24372147', 'CORE_MEMBER'],
    ['22374151', 'CORE_MEMBER'],
    ['24373014', 'CORE_MEMBER'],
    ['24371157', 'CORE_MEMBER'],
    ['24373434', 'CORE_MEMBER'],
    ['24373307', 'LEADER'],
    ['24373471', 'LEADER'],
    ['24373126', 'CORE_MEMBER'],
    ['24373325', 'CORE_MEMBER'],
  ]
  const realAccounts = [
    ['ZY2403127', 'COUNSELOR'],
    ['ZB25233A1', 'COUNSELOR'],
    ...rosterAccounts,
  ]
  for (const [account, role] of realAccounts) {
    const login = await expectSuccess('/api/auth/login', {
      method: 'POST',
      body: { account, password: '123456' },
    })
    assert(login.success === true, `真实账号 ${account} 应可登录。`)
    assert(login.user?.studentNo === account && login.user?.role === role, `真实账号 ${account} 的登录身份不正确。`)
  }

  step('验证 bootstrap、真实身份与 V1 持久化字段')
  const bootstrap = await expectSuccess('/api/dashboard/bootstrap')
  assert(Array.isArray(bootstrap.tasks) && Array.isArray(bootstrap.activities), 'bootstrap 缺少任务或活动。')
  assert(Array.isArray(bootstrap.submissions), 'bootstrap 缺少成果版本。')
  assert(Array.isArray(bootstrap.notifications), 'bootstrap 缺少业务通知。')
  assert(Array.isArray(bootstrap.workHourAppeals), 'bootstrap 缺少工时申诉。')
  assert(Array.isArray(bootstrap.dashboard?.submissions), 'dashboard 缺少成果审核待办。')
  assert(bootstrap.tasks.every((task) => typeof task.reviewStage === 'string'), '任务缺少成果审核阶段。')
  assert(typeof bootstrap.reports?.businessMetrics?.resultPassRate === 'number', '报表缺少成果通过率。')
  assert(Array.isArray(bootstrap.reports?.performanceItems), '报表缺少加权绩效明细。')
  assert(
    runTemporarySql("SELECT COUNT(*) FROM pragma_index_list('users') WHERE name='idx_users_volunteer_no_nonempty' AND [unique]=1;") === '1',
    '新库未创建志愿者编号唯一索引。',
  )

  const counselor = findUser(bootstrap, 'ZY2403127', 'COUNSELOR')
  const secondCounselor = findUser(bootstrap, 'ZB25233A1', 'COUNSELOR')
  const leader = findUser(bootstrap, '23371080', 'LEADER')
  const coreMember = findUser(bootstrap, '24371504', 'CORE_MEMBER')
  const initialReviewer = findUser(bootstrap, '23373297', 'MINISTER')
  const secondReviewer = findUser(bootstrap, '22374245', 'MINISTER')
  const alternateMinister = findUser(bootstrap, '23373005', 'MINISTER')
  const activity = bootstrap.activities.find((item) => item.organization === '本科学生会')
  assert(activity?.id, 'bootstrap 中没有本科学生会活动。')
  assert(bootstrap.workGroups.some((group) => group.name === temporaryGroupName), '临时第二工作组未刷新到模型。')
  assert(
    bootstrap.activities.every((item) => /^\d{4}-\d{2}-\d{2}$/.test(item.publishDate)),
    '活动发布日期必须只保留一个日期字段且只保留日期精度。',
  )
  assert(bootstrap.organization.rolePermissions?.length === 4, 'bootstrap 应返回四类身份权限。')
  const ministerPermissions = bootstrap.organization.rolePermissions
    .find((item) => item.role === 'MINISTER')?.menuPermissions ?? []
  const counselorPermissions = bootstrap.organization.rolePermissions
    .find((item) => item.role === 'COUNSELOR')?.menuPermissions ?? []
  assert(
    ministerPermissions.includes('CALENDAR') && ministerPermissions.includes('PUBLISH_TASK') &&
      ministerPermissions.includes('ORGANIZATION'),
    '主席部长缺少日历、建草稿或组织层级权限。',
  )
  assert(
    !counselorPermissions.includes('PUBLISH_TASK') && counselorPermissions.includes('ORGANIZATION'),
    '辅导员不应拥有发布任务权限，且仍应保留组织层级权限。',
  )
  const rosterUsers = bootstrap.users.filter((user) => user.organization === '本科学生会')
  assert(rosterUsers.length === 40, `本科学生会名册应为 40 人，实际为 ${rosterUsers.length} 人。`)
  assert(bootstrap.users.length === 42, `包含辅导员的活动账号应为 42 个，实际为 ${bootstrap.users.length} 个。`)
  assert(
    rosterAccounts.every(([studentNo, role]) =>
      rosterUsers.some((user) => user.studentNo === studentNo && user.loginName === studentNo && user.role === role)),
    'bootstrap 名册与 Excel 学号、登录名或身份映射不一致。',
  )
  const ministerUsers = bootstrap.users.filter((user) => user.role === 'MINISTER')
  assert(ministerUsers.length === 4, '应有四名副主席、部长或负责人账号。')
  assert(rosterUsers.filter((user) => user.role === 'LEADER').length === 7, '应有七名组长。')
  assert(rosterUsers.filter((user) => user.role === 'CORE_MEMBER').length === 29, '应有二十九名骨干。')
  const expectedRoleLabels = { COUNSELOR: '辅导员', MINISTER: '主席部长', LEADER: '组长', CORE_MEMBER: '骨干' }
  assert(
    bootstrap.users.every((user) => user.identityTag === expectedRoleLabels[user.role]),
    '用户可见身份标签必须统一为四身份文案。',
  )
  assert(bootstrap.users.every((user) => user.menuPermissions.includes('SETTINGS')), '所有身份必须可见流程配置菜单。')
  assert(leader.managedGroups.includes('机动组'), '机动组组长未获得负责组。')
  const mobileGroup = bootstrap.workGroups.find((group) => group.name === '机动组')
  assert(mobileGroup && coreMember.groupIds.includes(mobileGroup.id), '董奕豪未加入机动组。')
  const designGroup = bootstrap.workGroups.find((group) => group.name === '设计组')
  assert(designGroup?.leaderName === '李雨萱', `设计组主副部长应稳定为李雨萱，实际为 ${designGroup?.leaderName}。`)
  assert(designGroup.managerNames.includes('黄潇'), '设计组第二位副部长黄潇未出现在兼容负责人列表。')
  assert(
    ministerUsers.every((user) => JSON.stringify(user.menuPermissions) === JSON.stringify(ministerUsers[0].menuPermissions)),
    '同一身份成员必须继承相同菜单权限。',
  )
  assert(
    bootstrap.users.filter((user) => user.role === 'COUNSELOR')
      .every((user) => !user.menuPermissions.includes('PUBLISH_TASK')),
    '所有辅导员账号都必须移除 PUBLISH_TASK。',
  )

  step('验证组长工作积分导出权限、当前成员范围和固定菜单权限')
  const initialLeaderPermissions = bootstrap.organization.rolePermissions
    .find((item) => item.role === 'LEADER')?.menuPermissions ?? []
  assert(initialLeaderPermissions.includes('WORKHOURS'), '组长身份必须固定拥有 WORKHOURS 菜单权限。')
  assert(initialLeaderPermissions.includes('ORGANIZATION'), '组长身份必须固定拥有 ORGANIZATION 菜单权限。')
  assert(initialLeaderPermissions.includes('SETTINGS'), '组长身份必须固定拥有 SETTINGS 菜单权限。')
  const initialCorePermissions = bootstrap.organization.rolePermissions
    .find((item) => item.role === 'CORE_MEMBER')?.menuPermissions ?? []
  assert(initialCorePermissions.includes('ORGANIZATION'), '骨干必须固定拥有 ORGANIZATION 菜单权限。')
  assert(initialCorePermissions.includes('SETTINGS'), '骨干必须固定拥有 SETTINGS 菜单权限。')
  const mandatoryLeaderPermissions = await expectSuccess('/api/roles/LEADER/permissions', {
    method: 'PATCH',
    body: { permissionCodes: 'CALENDAR', operatorId: counselor.id },
  })
  assert(mandatoryLeaderPermissions.menuPermissions.includes('WORKHOURS'), '权限更新不能移除组长 WORKHOURS 权限。')
  assert(mandatoryLeaderPermissions.menuPermissions.includes('ORGANIZATION'), '权限更新不能移除全员 ORGANIZATION 权限。')
  assert(mandatoryLeaderPermissions.menuPermissions.includes('SETTINGS'), '权限更新不能移除全员 SETTINGS 权限。')
  const mandatoryCorePermissions = await expectSuccess('/api/roles/CORE_MEMBER/permissions', {
    method: 'PATCH',
    body: { permissionCodes: 'CALENDAR', operatorId: counselor.id },
  })
  assert(mandatoryCorePermissions.menuPermissions.includes('ORGANIZATION'), '权限更新不能移除骨干 ORGANIZATION 权限。')
  assert(mandatoryCorePermissions.menuPermissions.includes('SETTINGS'), '权限更新不能移除骨干 SETTINGS 权限。')
  const mandatoryMinisterPermissions = await expectSuccess('/api/roles/MINISTER/permissions', {
    method: 'PATCH',
    body: { permissionCodes: 'CALENDAR', operatorId: counselor.id },
  })
  assert(mandatoryMinisterPermissions.menuPermissions.includes('ORGANIZATION'), '权限更新不能移除主席部长 ORGANIZATION 权限。')
  assert(mandatoryMinisterPermissions.menuPermissions.includes('SETTINGS'), '权限更新不能移除主席部长 SETTINGS 权限。')
  assert(mandatoryMinisterPermissions.menuPermissions.includes('PUBLISH_TASK'), '权限更新不能移除主席部长 PUBLISH_TASK 权限。')
  await expectSuccess('/api/roles/LEADER/permissions', {
    method: 'PATCH',
    body: { permissionCodes: initialLeaderPermissions.join('|'), operatorId: counselor.id },
  })
  await expectSuccess('/api/roles/CORE_MEMBER/permissions', {
    method: 'PATCH',
    body: { permissionCodes: initialCorePermissions.join('|'), operatorId: counselor.id },
  })
  await expectSuccess('/api/roles/MINISTER/permissions', {
    method: 'PATCH',
    body: { permissionCodes: ministerPermissions.join('|'), operatorId: counselor.id },
  })
  runTemporarySql(`
    DELETE FROM role_menu_permissions
    WHERE permission_code='ORGANIZATION' OR (role='LEADER' AND permission_code='WORKHOURS')
       OR (role='MINISTER' AND permission_code='PUBLISH_TASK');
    DELETE FROM user_menu_permissions
    WHERE (permission_code='PUBLISH_TASK' AND user_id IN (SELECT id FROM users WHERE role='MINISTER'));
    INSERT OR IGNORE INTO role_menu_permissions(role,permission_code) VALUES('COUNSELOR','PUBLISH_TASK');
    INSERT OR IGNORE INTO user_menu_permissions(user_id,permission_code)
    SELECT id,'PUBLISH_TASK' FROM users WHERE role='COUNSELOR';
  `)
  await stopBackend()
  await startBackend()
  const repairedRolePermissions = (await expectSuccess('/api/dashboard/bootstrap')).organization.rolePermissions
  const repairedLeaderPermissions = repairedRolePermissions
    .find((item) => item.role === 'LEADER')?.menuPermissions ?? []
  assert(repairedLeaderPermissions.includes('WORKHOURS'), '后端启动应自动补回组长 WORKHOURS 权限。')
  assert(
    ['COUNSELOR', 'MINISTER', 'LEADER', 'CORE_MEMBER'].every((role) =>
      repairedRolePermissions.find((item) => item.role === role)?.menuPermissions.includes('ORGANIZATION')),
    '后端启动应自动补回四类身份的 ORGANIZATION 权限。',
  )
  assert(
    repairedRolePermissions.find((item) => item.role === 'MINISTER')?.menuPermissions.includes('PUBLISH_TASK'),
    '后端启动应自动补回主席部长 PUBLISH_TASK 权限。',
  )
  assert(
    !repairedRolePermissions.find((item) => item.role === 'COUNSELOR')?.menuPermissions.includes('PUBLISH_TASK') &&
      runTemporarySql(`SELECT COUNT(*) FROM user_menu_permissions p JOIN users u ON u.id=p.user_id
        WHERE u.role='COUNSELOR' AND p.permission_code='PUBLISH_TASK';`) === '0',
    '后端启动应清理辅导员角色及账号残留的 PUBLISH_TASK 权限。',
  )

  await expectFailure(`/api/work-points/export?operatorId=${coreMember.id}`, undefined, 403)
  await expectFailure(`/api/work-points/export?operatorId=${initialReviewer.id}`, undefined, 403)

  const exportResponse = await requestCsv(`/api/work-points/export?operatorId=${leader.id}`)
  assert(exportResponse.status === 200, `组长导出工作积分应返回 200，实际为 ${exportResponse.status}。`)
  assert(
    exportResponse.bytes[0] === 0xef && exportResponse.bytes[1] === 0xbb && exportResponse.bytes[2] === 0xbf,
    '工作积分 CSV 必须包含 UTF-8 BOM。',
  )
  assert(exportResponse.headers.get('content-type')?.startsWith('text/csv'), '工作积分导出类型应为 text/csv。')
  assert(exportResponse.headers.get('content-disposition')?.includes('attachment;'), '工作积分导出缺少附件响应头。')
  const exportRows = parseCsv(exportResponse.text)
  assert(
    JSON.stringify(exportRows[0]) === JSON.stringify([
      '工作组', '志愿者编号', '姓名', '学号/工号', '组织', '岗位',
      '累计填报工作积分', '累计有效工作积分', '待审核工作积分', '已驳回工作积分', '记录数', '参与任务数',
    ]),
    '工作积分 CSV 表头不完整。',
  )
  const exportedDataRows = exportRows.slice(1)
  const mobileMemberRows = exportedDataRows.filter((row) => row[0] === mobileGroup.name)
  const currentMobileMembers = bootstrap.users.filter(
    (user) => user.role === 'CORE_MEMBER' && user.groupIds.includes(mobileGroup.id),
  )
  assert(mobileMemberRows.length === currentMobileMembers.length, '导出必须为机动组每名当前成员保留一行。')
  assert(
    currentMobileMembers.every((user) => mobileMemberRows.some((row) => row[3] === user.studentNo)),
    '工作积分导出遗漏了当前零积分或有积分成员。',
  )
  assert(mobileMemberRows.some((row) => Number(row[6]) === 0 && Number(row[10]) === 0), '零积分成员必须保留一行。')
  assert(exportedDataRows.every((row) => leader.managedGroups.includes(row[0])), '组长导出包含了未负责工作组。')
  const outsideMember = bootstrap.users.find(
    (user) => user.role === 'CORE_MEMBER' && !user.groupIds.includes(mobileGroup.id),
  )
  assert(outsideMember && !exportedDataRows.some((row) => row[3] === outsideMember.studentNo), '导出泄露了其他组成员。')

  const expectedCorePoints = runTemporarySql(`
    SELECT COALESCE(SUM(w.hours),0),
           COALESCE(SUM(CASE WHEN w.review_status='已通过' THEN w.credited_hours ELSE 0 END),0),
           COALESCE(SUM(CASE WHEN w.review_status='待审核' THEN w.hours ELSE 0 END),0),
           COALESCE(SUM(CASE WHEN w.review_status='已驳回' THEN w.hours ELSE 0 END),0),
           COUNT(w.id),COUNT(DISTINCT w.task_id)
    FROM work_hours w JOIN tasks t ON t.id=w.task_id
    WHERE w.user_id=${coreMember.id} AND t.group_id=${mobileGroup.id};
  `).split('|').map(Number)
  const exportedCorePoints = mobileMemberRows.find((row) => row[3] === coreMember.studentNo)
  assert(exportedCorePoints, '导出缺少用于核对积分口径的机动组成员。')
  assert(
    expectedCorePoints.every((value, index) => Number(exportedCorePoints[index + 6]) === value),
    '导出的填报、有效、待审、驳回、记录或任务统计口径不正确。',
  )

  const additionalManagedGroup = bootstrap.workGroups.find((group) =>
    !leader.managedGroups.includes(group.name) && bootstrap.users.some(
      (user) => user.role === 'CORE_MEMBER' && user.groupIds.includes(group.id),
    ))
  assert(additionalManagedGroup, '缺少用于验证组长多工作组导出的测试组。')
  const escapedAdditionalGroup = additionalManagedGroup.name.replaceAll("'", "''")
  runTemporarySql(`INSERT INTO managed_groups(user_id,group_name,sort_order)
    VALUES(${leader.id},'${escapedAdditionalGroup}',99);`)
  const multiGroupRows = parseCsv((await requestCsv(`/api/work-points/export?operatorId=${leader.id}`)).text).slice(1)
  assert(multiGroupRows.some((row) => row[0] === additionalManagedGroup.name), '导出未覆盖组长负责的全部工作组。')
  runTemporarySql(`DELETE FROM managed_groups WHERE user_id=${leader.id} AND group_name='${escapedAdditionalGroup}';`)

  const noGroupLeader = bootstrap.users.find((user) => user.role === 'LEADER' && user.id !== leader.id)
  assert(noGroupLeader?.managedGroups.length, '缺少用于验证无负责组错误的组长账号。')
  runTemporarySql(`DELETE FROM managed_groups WHERE user_id=${noGroupLeader.id};`)
  await expectFailure(`/api/work-points/export?operatorId=${noGroupLeader.id}`, undefined, 400)
  noGroupLeader.managedGroups.forEach((groupName, index) => {
    runTemporarySql(`INSERT INTO managed_groups(user_id,group_name,sort_order)
      VALUES(${noGroupLeader.id},'${groupName.replaceAll("'", "''")}',${index + 1});`)
  })

  step('验证活动发布日期拒绝时分并按日保存')
  await expectFailure('/api/activities', {
    method: 'POST',
    body: {
      title: '日期格式拒绝测试',
      organization: activity.organization,
      columnName: '测试栏目',
      status: '待发布',
      publishDate: '2030-08-10 18:00',
      ownerName: counselor.name,
      summary: '带时分的活动日期应被拒绝。',
      operatorId: counselor.id,
    },
  }, 400)
  const datedActivity = await expectSuccess('/api/activities', {
    method: 'POST',
    body: {
      title: '日期精度测试',
      organization: activity.organization,
      columnName: '测试栏目',
      status: '待发布',
      publishDate: '2030-08-10',
      ownerName: counselor.name,
      summary: '活动发布日期只保存到日。',
      operatorId: initialReviewer.id,
    },
  })
  assert(datedActivity.publishDate === '2030-08-10', '活动单一发布日期保存精度不正确。')
  assert(datedActivity.ownerName === '新闻媒体中心' && datedActivity.ownerUserId === counselor.id, '活动需求方应统一显示为新闻媒体中心。')
  assert(!('plannedPublishTime' in datedActivity) && !('actualPublishTime' in datedActivity), '活动接口不应再返回计划/实际双日期字段。')

  step('验证辅导员只能登记和维护本人发起的宣传需求')
  const counselorDemandBody = {
    title: '辅导员宣传需求边界测试',
    organization: activity.organization,
    columnName: '需求测试',
    status: '已归档',
    publishDate: '2030-08-12',
    ownerName: counselor.name,
    summary: '需求方只提交需求，不维护任务或实际发布日期。',
    operatorId: counselor.id,
  }
  await expectFailure('/api/activities', {
    method: 'POST',
    body: { ...counselorDemandBody, ownerName: secondCounselor.name },
  }, 403)
  const counselorDemand = await expectSuccess('/api/activities', {
    method: 'POST',
    body: counselorDemandBody,
  })
  assert(
    counselorDemand.ownerName === '新闻媒体中心' && counselorDemand.ownerUserId === counselor.id &&
      counselorDemand.status === '待处理' && counselorDemand.publishDate === '2030-08-12',
    '辅导员新需求必须以本人为需求方、固定为待处理并维护单一预计发布日期。',
  )
  await expectFailure(`/api/activities/${counselorDemand.id}`, {
    method: 'PATCH',
    body: { title: '越权修改他人需求', operatorId: secondCounselor.id },
  }, 403)
  const counselorDemandUpdated = await expectSuccess(`/api/activities/${counselorDemand.id}`, {
    method: 'PATCH',
    body: {
      title: '辅导员宣传需求边界测试（补充）',
      ownerName: secondCounselor.name,
      status: '已归档',
      publishDate: '2030-08-13',
      operatorId: counselor.id,
    },
  })
  assert(
    counselorDemandUpdated.title.endsWith('（补充）') &&
      counselorDemandUpdated.ownerName === '新闻媒体中心' && counselorDemandUpdated.ownerUserId === counselor.id &&
      counselorDemandUpdated.status === '待处理' && counselorDemandUpdated.publishDate === '2030-08-13',
    '辅导员补充本人需求时必须保留负责人、受理状态并继续维护单一预计发布日期。',
  )

  const suffix = Date.now()
  const overdueTaskName = `V1 跨组逾期测试 ${suffix}`

  step('验证草稿工作组必须与活动属于同一组织')
  await expectFailure('/api/tasks/drafts', {
    method: 'POST',
    body: {
      activityId: activity.id,
      publishDate: localDate(),
      taskName: `V1 异组织草稿拒绝测试 ${suffix}`,
      description: '异组织工作组不能用于该活动草稿。',
      taskType: '流程验证',
      groupName: crossOrganizationGroupName,
      participantSpec: '',
      primaryAssigneeId: null,
      deadline: localDateTime(2),
      needWorkHour: false,
      priority: '中',
      operatorId: initialReviewer.id,
    },
  }, 400)

  step('验证多工作组草稿原子拆分为彼此独立的子任务')
  const batchTaskName = `V1 多工作组子任务 ${suffix}`
  const batchDraftBody = {
    activityId: activity.id,
    publishDate: localDate(1),
    taskName: batchTaskName,
    description: '同一宣传事项按工作组拆成独立子任务。',
    taskType: '协同宣传',
    deadline: localDateTime(24),
    needWorkHour: true,
    priority: '高',
    performanceWeight: 1.5,
    operatorId: initialReviewer.id,
  }
  await expectFailure('/api/tasks/drafts/batch', {
    method: 'POST',
    body: { ...batchDraftBody, groupSpec: mobileGroup.name },
  }, 400)
  const tasksBeforeRejectedBatch = Number(runTemporarySql('SELECT COUNT(*) FROM tasks;'))
  await expectFailure('/api/tasks/drafts/batch', {
    method: 'POST',
    body: { ...batchDraftBody, groupSpec: `${mobileGroup.name}|${crossOrganizationGroupName}` },
  }, 400)
  assert(
    Number(runTemporarySql('SELECT COUNT(*) FROM tasks;')) === tasksBeforeRejectedBatch,
    '批量草稿任一工作组校验失败时不能留下部分任务。',
  )
  const batchDrafts = await expectSuccess('/api/tasks/drafts/batch', {
    method: 'POST',
    body: { ...batchDraftBody, groupSpec: `${mobileGroup.name}|${designGroup.name}|${mobileGroup.name}` },
  })
  assert(Array.isArray(batchDrafts) && batchDrafts.length === 2, '重复工作组去重后应返回两个子任务。')
  assert(
    new Set(batchDrafts.map((task) => task.groupName)).size === 2 &&
      batchDrafts.some((task) => task.groupName === mobileGroup.name) &&
      batchDrafts.some((task) => task.groupName === designGroup.name),
    '批量草稿未按工作组分别创建任务。',
  )
  assert(
    batchDrafts.every((task) => task.publicationStatus === '草稿' && task.status === '待分配' &&
      task.participants.length === 0 && task.assigneeName === ''),
    '批量子任务必须以无参与人、无主要负责人的待分配草稿创建。',
  )
  const batchTaskIds = batchDrafts.map((task) => task.id)
  assert(
    Number(runTemporarySql(`SELECT COUNT(*) FROM task_audit_logs WHERE task_id IN (${batchTaskIds.join(',')}) AND action='创建草稿';`)) === 2,
    '每个批量子任务都必须生成创建草稿审计记录。',
  )
  const mobileBatchDraft = batchDrafts.find((task) => task.groupName === mobileGroup.name)
  const designBatchDraft = batchDrafts.find((task) => task.groupName === designGroup.name)
  const assignedBatchDraft = await expectSuccess(`/api/tasks/${mobileBatchDraft.id}/assignment`, {
    method: 'PATCH',
    body: {
      groupName: mobileGroup.name,
      participantSpec: `${coreMember.id}~负责机动组子任务`,
      primaryAssigneeId: coreMember.id,
      operatorId: initialReviewer.id,
    },
  })
  const unchangedBatchDraft = (await expectSuccess('/api/dashboard/bootstrap')).tasks
    .find((task) => task.id === designBatchDraft.id)
  assert(assignedBatchDraft.participants.length === 1, '批量子任务应能独立配置参与人。')
  assert(unchangedBatchDraft?.participants.length === 0, '配置一个子任务不应影响另一个工作组子任务。')

  step('验证辅导员不得分配任务，主席部长仅可在本组织选组与执行人')
  const crossGroupDraft = await expectSuccess('/api/tasks/drafts', {
    method: 'POST',
    body: {
      activityId: activity.id,
      publishDate: localDate(),
      taskName: overdueTaskName,
      description: '在临时库验证跨组分配和逾期通知。',
      taskType: '流程验证',
      groupName: '',
      participantSpec: '',
      primaryAssigneeId: null,
      deadline: localDateTime(-2),
      needWorkHour: false,
      priority: '中',
      operatorId: initialReviewer.id,
    },
  })
  const overdueTaskId = crossGroupDraft.task?.id
  assert(overdueTaskId && crossGroupDraft.task.publicationStatus === '草稿', '跨组任务草稿创建失败。')
  const foreignMinisterId = 9901
  runTemporarySql(`INSERT INTO users(
      id,name,student_no,login_name,password_hash,phone,role,post_name,identity_tag,organization,status
    ) VALUES(
      ${foreignMinisterId},'异组织部长','V1-FOREIGN-MINISTER','V1-FOREIGN-MINISTER',
      '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92',
      '','MINISTER','研会宣传部部长','主席部长','研究生会','ACTIVE'
    );`)
  await expectFailure(`/api/tasks/${overdueTaskId}/assignment`, {
    method: 'PATCH',
    body: {
      groupName: temporaryGroupName,
      participantSpec: `${alternateMinister.id}~异组织越权验证`,
      primaryAssigneeId: alternateMinister.id,
      operatorId: foreignMinisterId,
    },
  }, 403)
  await expectFailure(`/api/tasks/${overdueTaskId}/assignment`, {
    method: 'PATCH',
    body: { groupName: temporaryGroupName, operatorId: counselor.id },
  }, 403)
  const crossGroupSpec = `${alternateMinister.id}~负责临时跨组流程验证`
  await expectFailure(`/api/tasks/${overdueTaskId}/assignment`, {
    method: 'PATCH',
    body: {
      groupName: temporaryGroupName,
      participantSpec: crossGroupSpec,
      primaryAssigneeId: alternateMinister.id,
      operatorId: counselor.id,
    },
  }, 403)
  const ministerCrossGroupAssigned = await expectSuccess(`/api/tasks/${overdueTaskId}/assignment`, {
    method: 'PATCH',
    body: {
      groupName: temporaryGroupName,
      participantSpec: crossGroupSpec,
      primaryAssigneeId: alternateMinister.id,
      operatorId: initialReviewer.id,
    },
  })
  assert(ministerCrossGroupAssigned.groupName === temporaryGroupName, '主席部长应能选择本组织任意已维护工作组。')
  assert(ministerCrossGroupAssigned.participants[0]?.userId === alternateMinister.id, '跨组执行人保存失败。')
  await expectFailure(`/api/tasks/${overdueTaskId}/publish`, {
    method: 'POST',
    body: { publishDate: localDate(), operatorId: counselor.id },
  }, 403)
  await expectFailure(`/api/tasks/${overdueTaskId}/publish`, {
    method: 'POST',
    body: { publishDate: localDate(), operatorId: foreignMinisterId },
  }, 403)
  const publishedCrossGroup = await expectSuccess(`/api/tasks/${overdueTaskId}/publish`, {
    method: 'POST',
    body: { publishDate: localDate(), operatorId: initialReviewer.id },
  })
  assert(publishedCrossGroup.task?.publicationStatus === '已发布', '主席部长未能发布跨组草稿。')
  await expectFailure('/api/tasks/publish', {
    method: 'POST',
    body: { activityId: activity.id, publishDate: localDate(), taskName: '禁止辅导员直接建正式任务', operatorId: counselor.id },
  }, 403)
  await expectFailure('/api/tasks/publish', {
    method: 'POST',
    body: { activityId: activity.id, publishDate: localDate(), taskName: '禁止绕过草稿直接建正式任务', operatorId: initialReviewer.id },
  }, 400)

  const participantSpec = `${leader.id}~负责进度跟进|${coreMember.id}~负责成果制作与工时填报`
  const taskName = `V1 完整链路 ${suffix}`
  const performanceWeight = 2.5

  step('验证部长创建带绩效权重的草稿并分配执行人')
  await expectFailure('/api/tasks/drafts', {
    method: 'POST',
    body: {
      activityId: activity.id,
      publishDate: localDate(1),
      taskName: `${taskName} 权重越界`,
      description: '权重越界应拒绝。',
      taskType: '流程验证',
      deadline: localDateTime(24),
      performanceWeight: 10.1,
      operatorId: initialReviewer.id,
    },
  }, 400)
  const draftResult = await expectSuccess('/api/tasks/drafts', {
    method: 'POST',
    body: {
      activityId: activity.id,
      publishDate: localDate(1),
      taskName,
      description: '验证两级成果审核、工时申诉、加权绩效、通知与归档门禁。',
      taskType: '综合宣传',
      groupName: '机动组',
      participantSpec,
      primaryAssigneeId: coreMember.id,
      deadline: localDateTime(24),
      needWorkHour: true,
      priority: '高',
      performanceWeight,
      operatorId: initialReviewer.id,
    },
  })
  const taskId = draftResult.task?.id
  assert(taskId, '任务草稿创建后未返回任务编号。')
  const draftBootstrap = await expectSuccess('/api/dashboard/bootstrap')
  assert(
    !draftBootstrap.tasks.some((item) => item.id === taskId) &&
      !draftBootstrap.calendarEntries.some((item) => item.taskId === taskId) &&
      draftBootstrap.activities.some((item) => item.id === activity.id && item.status === '已受理'),
    '未下发内容不得进入任务中心或宣传日历，并应继续留在宣传需求。',
  )
  assert(draftResult.task.publicationStatus === '草稿' && draftResult.calendarEntry === null, '草稿状态或日历投影不正确。')
  assertNumberNear(draftResult.task.performanceWeight, performanceWeight, '任务绩效权重保存错误')
  await expectFailure(`/api/tasks/${taskId}/assignment`, {
    method: 'PATCH',
    body: { groupName: temporaryGroupName, participantSpec, primaryAssigneeId: coreMember.id, operatorId: leader.id },
  }, 403)
  await expectFailure(`/api/tasks/${taskId}/assignment`, {
    method: 'PATCH',
    body: { groupName: '机动组', participantSpec, primaryAssigneeId: coreMember.id, operatorId: coreMember.id },
  }, 403)
  const assignedTask = await expectSuccess(`/api/tasks/${taskId}/assignment`, {
    method: 'PATCH',
    body: { groupName: '机动组', participantSpec, primaryAssigneeId: coreMember.id, operatorId: initialReviewer.id },
  })
  assert(assignedTask.participants.length === 2, '部长分配后应有两名参与人。')
  assert(assignedTask.participants.some((item) => item.userId === coreMember.id && item.isPrimary), '骨干应为主要负责人。')

  step('验证辅导员不得正式发布，主席部长发布后自动生成日历')
  await expectFailure(`/api/tasks/${taskId}/publish`, {
    method: 'POST',
    body: { publishDate: localDate(1), operatorId: counselor.id },
  }, 403)
  const published = await expectSuccess(`/api/tasks/${taskId}/publish`, {
    method: 'POST',
    body: { publishDate: localDate(1), operatorId: initialReviewer.id },
  })
  assert(published.task?.publicationStatus === '已发布', '主席部长发布后任务状态不正确。')
  assert(published.calendarEntry?.taskName === taskName, '正式发布未自动生成对应日历。')
  assert(published.calendarEntry?.publishedByRole === 'MINISTER', '宣传日历发布身份必须记录为主席部长。')
  const dispatchedBootstrap = await expectSuccess('/api/dashboard/bootstrap')
  assert(
    dispatchedBootstrap.tasks.some((item) => item.id === taskId && item.status === '进行中') &&
      dispatchedBootstrap.calendarEntries.some((item) => item.taskId === taskId) &&
      dispatchedBootstrap.activities.some((item) => item.id === activity.id && item.status === '已转任务'),
    '任务下发后必须同时进入任务中心和宣传日历，并将宣传需求标记为已转任务。',
  )
  const calendarEntryId = published.calendarEntry?.id
  assert(calendarEntryId, '正式发布后未返回日历编号。')

  step('验证宣传日历只维护一个日期，并联动更新任务与活动发布日期')
  await expectFailure(`/api/calendar/${calendarEntryId}`, {
    method: 'PATCH',
    body: { publishDate: localDate(6), operatorId: counselor.id },
  }, 403)
  await expectFailure(`/api/calendar/${calendarEntryId}`, {
    method: 'PATCH',
    body: { publishDate: localDate(6), operatorId: foreignMinisterId },
  }, 403)
  await expectFailure(`/api/calendar/${calendarEntryId}`, {
    method: 'PATCH',
    body: { publishDate: `${localDate(6)} 18:00`, operatorId: secondReviewer.id },
  }, 400)
  const linkedPublishDate = localDate(6)
  const updatedCalendar = await expectSuccess(`/api/calendar/${calendarEntryId}`, {
    method: 'PATCH',
    body: { publishDate: linkedPublishDate, operatorId: secondReviewer.id },
  })
  assert(updatedCalendar.publishDate === linkedPublishDate, '宣传日历日期更新失败。')
  assert(
    runTemporarySql(`SELECT publish_date FROM tasks WHERE id=${taskId};`) === linkedPublishDate &&
      runTemporarySql(`SELECT publish_date FROM calendar_entries WHERE id=${calendarEntryId};`) === linkedPublishDate &&
      runTemporarySql(`SELECT publish_date FROM activities WHERE id=${activity.id};`) === linkedPublishDate,
    '日历日期未同时联动到任务、活动和日历记录。',
  )
  runTemporarySql(`DELETE FROM users WHERE id=${foreignMinisterId};`)

  await expectFailure(`/api/tasks/${taskId}/status`, {
    method: 'PATCH',
    body: { status: '待填报工时', operatorId: counselor.id },
  }, 403)

  step('验证分配、临期、逾期通知及读取权限')
  const initialNotifications = await expectSuccess('/api/notifications')
  const assignedNotification = initialNotifications.find((item) =>
    item.taskId === taskId && item.userId === coreMember.id && item.type === 'TASK_ASSIGNED')
  assert(assignedNotification, '缺少发给骨干的任务分配通知。')
  assert(initialNotifications.some((item) => item.taskId === taskId && item.type === 'TASK_DUE_SOON'), '缺少临近截止通知。')
  assert(initialNotifications.some((item) => item.taskId === overdueTaskId && item.type === 'TASK_OVERDUE'), '缺少任务逾期通知。')
  await expectFailure(`/api/notifications/${assignedNotification.id}/read`, {
    method: 'PATCH',
    body: { operatorId: initialReviewer.id },
  }, 403)
  const readNotification = await expectSuccess(`/api/notifications/${assignedNotification.id}/read`, {
    method: 'PATCH',
    body: { operatorId: coreMember.id },
  })
  assert(readNotification.read === true, '通知读取状态更新失败。')

  const baselineReports = await expectSuccess('/api/reports/summary')
  const baselineCore = performanceItem(baselineReports, coreMember.id)
  const baselineLeader = performanceItem(baselineReports, leader.id)
  const baselineEditor = performanceItem(baselineReports, initialReviewer.id)
  const baselineEffectiveHours = baselineReports.businessMetrics.effectiveHours

  step('验证归档前置门禁与成果首版退回修订')
  await expectFailure(`/api/tasks/${taskId}/archive`, {
    method: 'POST',
    body: { archiveLink: 'https://example.test/archive/v1-smoke', archiveTitle: 'V1 冒烟归档', operatorId: initialReviewer.id },
  }, 400)
  await expectFailure(`/api/tasks/${taskId}/submissions`, {
    method: 'POST',
    body: { type: '图文成果', fileName: 'forbidden.zip', operatorId: alternateMinister.id },
  }, 403)
  const firstSubmission = await expectSuccess(`/api/tasks/${taskId}/submissions`, {
    method: 'POST',
    body: {
      type: '图文成果',
      fileName: 'v1-draft.zip',
      link: 'https://example.test/results/v1',
      operatorId: coreMember.id,
    },
  })
  assert(firstSubmission.versionNo === 1 && firstSubmission.reviewStage === '部长初审', '首次成果未进入部长初审。')
  await expectFailure(`/api/submissions/${firstSubmission.id}/review`, {
    method: 'PATCH',
    body: { decision: '通过', comment: '主席不能承担部长初审。', operatorId: secondReviewer.id },
  }, 403)
  const returnedSubmission = await expectSuccess(`/api/submissions/${firstSubmission.id}/review`, {
    method: 'PATCH',
    body: { decision: '不通过', comment: '请补充移动端成品与正式链接。', operatorId: initialReviewer.id },
  })
  assert(returnedSubmission.status === '退回修改' && returnedSubmission.reviewStage === '退回修改', '首版成果未退回修改。')
  const revisedSubmission = await expectSuccess(`/api/tasks/${taskId}/submissions`, {
    method: 'POST',
    body: {
      type: '图文成果',
      fileName: 'v2-final.zip',
      link: 'https://example.test/results/v2',
      operatorId: coreMember.id,
    },
  })
  assert(revisedSubmission.versionNo === 2, '修订成果未生成第二版本。')
  await expectFailure(`/api/submissions/${firstSubmission.id}/review`, {
    method: 'PATCH',
    body: { decision: '通过', comment: '旧版本不可复审。', operatorId: initialReviewer.id },
  }, 400)

  step('验证两名不同主席部长完成成果两级审核')
  const initiallyPassed = await expectSuccess(`/api/submissions/${revisedSubmission.id}/review`, {
    method: 'PATCH',
    body: { decision: '通过', comment: '部长初审通过。', operatorId: initialReviewer.id },
  })
  assert(initiallyPassed.reviewStage === '主席部长复审', '部长初审后未进入主席部长复审。')
  await expectFailure(`/api/submissions/${revisedSubmission.id}/review`, {
    method: 'PATCH',
    body: { decision: '通过', comment: '同一人不得复审。', operatorId: initialReviewer.id },
  }, 403)
  const finallyPassed = await expectSuccess(`/api/submissions/${revisedSubmission.id}/review`, {
    method: 'PATCH',
    body: { decision: '通过', comment: '主席复审通过。', operatorId: secondReviewer.id },
  })
  assert(finallyPassed.status === '已通过' && finallyPassed.reviewStage === '已通过', '二审通过后成果状态不正确。')
  assert(finallyPassed.reviews?.length === 2, '成果应返回完整的初审和复审历史。')
  assert(
    finallyPassed.reviews[0]?.reviewerId === initialReviewer.id &&
      finallyPassed.reviews[1]?.reviewerId === secondReviewer.id,
    '成果审核历史的审核人顺序不正确。',
  )
  assert(finallyPassed.counselorDecision === '未操作', '辅导员默认状态应为未操作。')
  await expectFailure(`/api/submissions/${revisedSubmission.id}/review`, {
    method: 'PATCH',
    body: { decision: '待定', comment: '辅导员不再参与成果审核。', operatorId: counselor.id },
  }, 403)
  const passedWithoutCounselorReview = (await expectSuccess('/api/dashboard/bootstrap')).submissions
    .find((item) => item.id === revisedSubmission.id)
  assert(
    passedWithoutCounselorReview?.counselorDecision === '未操作' &&
      passedWithoutCounselorReview.reviews?.length === 2,
    '拒绝辅导员成果审核后，不应写入 counselor_decision 或新增审核历史。',
  )
  assert(
    !(await expectSuccess('/api/notifications')).some((item) =>
      item.taskId === taskId && item.type === 'RESULT_OPTIONAL_COUNSELOR_REVIEW'),
    '成果二审通过后不应再生成辅导员可选审核通知。',
  )
  const taskAfterReview = (await expectSuccess('/api/tasks')).find((item) => item.id === taskId)
  assert(taskAfterReview?.status === '待填报工时', '成果二审通过后未进入待填报工时。')

  step('验证两级成果审核完成后可直接填报工作积分并紧急代改')
  const coreHour = await expectSuccess('/api/workhours', {
    method: 'POST',
    body: {
      taskId,
      workDate: localDate(),
      hours: 4,
      description: '完成版式、移动端适配与成品导出。',
      operatorId: coreMember.id,
    },
  })
  assert(coreHour.reviewStatus === '待审核', '两级成果审核完成后应能直接填报工作积分。')
  await expectFailure(`/api/submissions/${revisedSubmission.id}/review`, {
    method: 'PATCH',
    body: { decision: '不通过', comment: '已有工时后不得反向退回。', operatorId: counselor.id },
  }, 403)
  await expectFailure(`/api/workhours/${coreHour.id}/appeals`, {
    method: 'POST',
    body: { requestedHours: 8, reason: '待审核记录不能申诉。', operatorId: coreMember.id },
  }, 400)
  await expectFailure(`/api/workhours/${coreHour.id}/emergency-edit`, {
    method: 'PATCH',
    body: { hours: 6, description: '骨干不能代改。', reason: '权限验证', operatorId: coreMember.id },
  }, 403)
  await expectFailure(`/api/workhours/${coreHour.id}/emergency-edit`, {
    method: 'PATCH',
    body: { hours: 6, description: '缺少代改原因。', reason: '', operatorId: initialReviewer.id },
  }, 400)
  const editedCoreHour = await expectSuccess(`/api/workhours/${coreHour.id}/emergency-edit`, {
    method: 'PATCH',
    body: {
      hours: 6,
      description: '部长紧急补充成品适配工作量。',
      reason: '骨干临时无法在线，先代为修订并留痕。',
      operatorId: initialReviewer.id,
    },
  })
  assert(editedCoreHour.editedBy === initialReviewer.name, '紧急代改人未记录。')
  assert(
    editedCoreHour.userId === coreMember.id && editedCoreHour.userStudentNo === coreMember.studentNo,
    '紧急代改响应未返回原填报人的稳定身份。',
  )
  assert(
    editedCoreHour.editedById === initialReviewer.id &&
      editedCoreHour.editorStudentNo === initialReviewer.studentNo,
    '紧急代改响应未返回代改人的稳定身份。',
  )
  assertNumberNear(editedCoreHour.creditedHours, 3, '代改后原填报人应暂计 50%')
  assertNumberNear(editedCoreHour.editorCreditedHours, 3, '代改后代改人应暂计 50%')
  await expectFailure(`/api/workhours/${coreHour.id}/review`, {
    method: 'PATCH',
    body: { status: '已通过', comment: '代改人不得审核自己的修订。', operatorId: initialReviewer.id },
  }, 403)
  const approvedCoreHour = await expectSuccess(`/api/workhours/${coreHour.id}/review`, {
    method: 'PATCH',
    body: { status: '已通过', comment: '代改留痕完整，审核通过。', operatorId: secondReviewer.id },
  })
  assert(approvedCoreHour.reviewStatus === '已通过', '代改工时审核失败。')

  step('验证工时申诉修订后仍按 50/50 计入绩效')
  await expectFailure(`/api/workhours/${coreHour.id}/appeals`, {
    method: 'POST',
    body: { requestedHours: 8, reason: '非本人尝试申诉。', operatorId: leader.id },
  }, 403)
  const appeal = await expectSuccess(`/api/workhours/${coreHour.id}/appeals`, {
    method: 'POST',
    body: { requestedHours: 8, reason: '补充遗漏的移动端联调与导出时间。', operatorId: coreMember.id },
  })
  assert(appeal.status === '待处理' && appeal.requestedHours === 8, '工时申诉创建失败。')
  await expectFailure(`/api/workhours/${coreHour.id}/appeals`, {
    method: 'POST',
    body: { requestedHours: 9, reason: '同一工时重复申诉。', operatorId: coreMember.id },
  }, 400)
  await expectFailure(`/api/workhour-appeals/${appeal.id}/review`, {
    method: 'PATCH',
    body: { status: '已通过', comment: '代改获益人不得审批相关申诉。', operatorId: initialReviewer.id },
  }, 403)
  const approvedAppeal = await expectSuccess(`/api/workhour-appeals/${appeal.id}/review`, {
    method: 'PATCH',
    body: { status: '已通过', comment: '核对记录后同意修订为 8 小时。', operatorId: secondCounselor.id },
  })
  assert(approvedAppeal.status === '已通过', '辅导员审批工时申诉失败。')
  const appealedHour = (await expectSuccess('/api/workhours')).find((item) => item.id === coreHour.id)
  assertNumberNear(appealedHour?.hours, 8, '申诉通过后工时未修订')
  assertNumberNear(appealedHour?.creditedHours, 4, '申诉后原填报人应计 50%')
  assertNumberNear(appealedHour?.editorCreditedHours, 4, '申诉后代改人应计 50%')

  step('验证缺少任一参与人工时时不能归档')
  await expectFailure(`/api/tasks/${taskId}/archive`, {
    method: 'POST',
    body: { archiveLink: 'https://example.test/archive/v1-smoke', archiveTitle: 'V1 冒烟归档', operatorId: initialReviewer.id },
  }, 400)
  const leaderHour = await expectSuccess('/api/workhours', {
    method: 'POST',
    body: {
      taskId,
      workDate: localDate(),
      hours: 1,
      description: '完成进度跟进和协作记录整理。',
      operatorId: leader.id,
    },
  })
  await expectSuccess(`/api/workhours/${leaderHour.id}/review`, {
    method: 'PATCH',
    body: { status: '已通过', comment: '审核通过。', operatorId: initialReviewer.id },
  })
  const readyTask = (await expectSuccess('/api/tasks')).find((item) => item.id === taskId)
  assert(readyTask?.status === '待整理归档', '全部参与人工时通过后未进入待整理归档。')

  step('验证待处理工时申诉会阻断归档')
  const pendingLeaderAppeal = await expectSuccess(`/api/workhours/${leaderHour.id}/appeals`, {
    method: 'POST',
    body: { requestedHours: 2, reason: '申诉处理前不应允许任务归档。', operatorId: leader.id },
  })
  await expectFailure(`/api/tasks/${taskId}/archive`, {
    method: 'POST',
    body: { archiveLink: 'https://example.test/archive/v1-smoke', archiveTitle: 'V1 冒烟归档', operatorId: initialReviewer.id },
  }, 400)
  await expectSuccess(`/api/workhour-appeals/${pendingLeaderAppeal.id}/review`, {
    method: 'PATCH',
    body: { status: '已驳回', comment: '核对记录后维持原工时。', operatorId: secondCounselor.id },
  })

  step('验证六类关键通知与加权绩效汇总')
  const notifications = await expectSuccess('/api/notifications')
  const requiredNotifications = [
    [taskId, 'TASK_ASSIGNED'],
    [taskId, 'TASK_DUE_SOON'],
    [overdueTaskId, 'TASK_OVERDUE'],
    [taskId, 'RESULT_RETURNED'],
    [taskId, 'RESULT_REVIEW'],
    [taskId, 'TASK_ARCHIVE_READY'],
  ]
  for (const [notificationTaskId, type] of requiredNotifications) {
    assert(notifications.some((item) => item.taskId === notificationTaskId && item.type === type), `缺少关键通知 ${type}。`)
  }
  assert(notifications.some((item) => item.taskId === taskId && item.type === 'WORKHOUR_APPEAL'), '缺少工时申诉待办通知。')
  assert(notifications.some((item) => item.taskId === taskId && item.type === 'WORKHOUR_APPEAL_RESULT'), '缺少工时申诉结果通知。')

  const weightedReports = await expectSuccess('/api/reports/summary')
  const weightedCore = performanceItem(weightedReports, coreMember.id)
  const weightedLeader = performanceItem(weightedReports, leader.id)
  const weightedEditor = performanceItem(weightedReports, initialReviewer.id)
  assertNumberNear(weightedCore.effectiveHours - baselineCore.effectiveHours, 4, '骨干有效工时增量错误')
  assertNumberNear(weightedCore.weightedPerformance - baselineCore.weightedPerformance, 4 * performanceWeight, '骨干加权绩效增量错误')
  assertNumberNear(weightedEditor.effectiveHours - baselineEditor.effectiveHours, 4, '代改部长有效工时增量错误')
  assertNumberNear(weightedEditor.weightedPerformance - baselineEditor.weightedPerformance, 4 * performanceWeight, '代改部长加权绩效增量错误')
  assertNumberNear(weightedLeader.effectiveHours - baselineLeader.effectiveHours, 1, '组长有效工时增量错误')
  assertNumberNear(weightedLeader.weightedPerformance - baselineLeader.weightedPerformance, performanceWeight, '组长加权绩效增量错误')
  assertNumberNear(weightedReports.businessMetrics.effectiveHours - baselineEffectiveHours, 9, '有效工时总量增量错误')

  step('验证满足成果与工时门禁后部长可以归档')
  const archived = await expectSuccess(`/api/tasks/${taskId}/archive`, {
    method: 'POST',
    body: { archiveLink: 'https://example.test/archive/v1-smoke', archiveTitle: 'V1 冒烟归档', operatorId: initialReviewer.id },
  })
  assert(archived.status === '已完成', '归档后任务应为已完成。')
  await expectFailure(`/api/tasks/${taskId}/assignment`, {
    method: 'PATCH',
    body: { groupName: temporaryGroupName, participantSpec, primaryAssigneeId: coreMember.id, operatorId: initialReviewer.id },
  }, 400)
  await expectFailure(`/api/workhours/${coreHour.id}/appeals`, {
    method: 'POST',
    body: { requestedHours: 9, reason: '已归档任务应先按流程重开。', operatorId: coreMember.id },
  }, 400)

  step('验证成果提交人不得自审且辅导员不能参与成果审核')
  const crossSubmission = await expectSuccess(`/api/tasks/${overdueTaskId}/submissions`, {
    method: 'POST',
    body: {
      type: '跨组成果',
      fileName: 'cross-group-v1.zip',
      link: 'https://example.test/results/cross-v1',
      operatorId: alternateMinister.id,
    },
  })
  await expectFailure(`/api/submissions/${crossSubmission.id}/review`, {
    method: 'PATCH',
    body: { decision: '通过', comment: '成果提交人不得自审。', operatorId: alternateMinister.id },
  }, 403)
  await expectSuccess(`/api/submissions/${crossSubmission.id}/review`, {
    method: 'PATCH',
    body: { decision: '通过', comment: '部长初审通过。', operatorId: initialReviewer.id },
  })
  await expectSuccess(`/api/submissions/${crossSubmission.id}/review`, {
    method: 'PATCH',
    body: { decision: '通过', comment: '主席复审通过。', operatorId: secondReviewer.id },
  })
  await expectFailure(`/api/submissions/${crossSubmission.id}/review`, {
    method: 'PATCH',
    body: { decision: '待定', comment: '辅导员不再参与成果审核。', operatorId: counselor.id },
  }, 403)
  const crossPassedSubmission = (await expectSuccess('/api/dashboard/bootstrap')).submissions
    .find((item) => item.id === crossSubmission.id)
  assert(
    crossPassedSubmission?.counselorDecision === '未操作' && crossPassedSubmission.reviews?.length === 2,
    '旧辅导员意见字段应保留默认值，且新成果只能有两级审核历史。',
  )
  const crossReadyTask = (await expectSuccess('/api/tasks')).find((item) => item.id === overdueTaskId)
  assert(crossReadyTask?.status === '待整理归档', '两级审核通过后无工作积分任务应进入待整理归档。')
  await expectSuccess(`/api/tasks/${overdueTaskId}/archive`, {
    method: 'POST',
    body: { archiveLink: 'https://example.test/archive/cross-v1', archiveTitle: '跨组任务归档', operatorId: initialReviewer.id },
  })

  step('验证主要负责人填写原因后重开任务并提交新版本')
  await expectFailure(`/api/tasks/${overdueTaskId}/reopen`, {
    method: 'POST',
    body: { reason: '辅导员不得维护或重开任务。', operatorId: counselor.id },
  }, 403)
  const reopenedCrossTask = await expectSuccess(`/api/tasks/${overdueTaskId}/reopen`, {
    method: 'POST',
    body: { reason: '需补充正式版成果文件。', operatorId: alternateMinister.id },
  })
  assert(
    reopenedCrossTask.status === '审核修改中' && reopenedCrossTask.reviewStage === '退回修改',
    '重开后应进入可重新提交成果的阶段。',
  )
  assert(!reopenedCrossTask.archiveLink && !reopenedCrossTask.archiveTitle, '重开后应清空当前归档结果。')
  const crossRevision = await expectSuccess(`/api/tasks/${overdueTaskId}/submissions`, {
    method: 'POST',
    body: {
      type: '跨组成果',
      fileName: 'cross-group-v2.zip',
      link: 'https://example.test/results/cross-v2',
      operatorId: alternateMinister.id,
    },
  })
  assert(crossRevision.versionNo === 2, '重开后应新增成果版本而不覆盖旧版本。')
  await expectSuccess(`/api/submissions/${crossRevision.id}/review`, {
    method: 'PATCH',
    body: { decision: '通过', comment: '重开版本初审通过。', operatorId: initialReviewer.id },
  })
  await expectSuccess(`/api/submissions/${crossRevision.id}/review`, {
    method: 'PATCH',
    body: { decision: '通过', comment: '重开版本复审通过。', operatorId: secondReviewer.id },
  })
  await expectSuccess(`/api/tasks/${overdueTaskId}/archive`, {
    method: 'POST',
    body: { archiveLink: 'https://example.test/archive/cross-v2', archiveTitle: '跨组任务修订归档', operatorId: initialReviewer.id },
  })

  step('准备验证名册同步、旧演示账号窄范围迁移与唯一键冲突兼容')
  const retainedPassword = 'roster-preserved-password'
  const retainedPasswordHash = createHash('sha256').update(retainedPassword).digest('hex')
  runTemporarySql(`UPDATE users SET password_hash='${retainedPasswordHash}' WHERE student_no='${coreMember.studentNo}';`)
  runTemporarySql(`INSERT INTO users(name,student_no,login_name,password_hash,phone,role,post_name,identity_tag,organization,status)
    VALUES('旧名单测试成员','V1-LEGACY-ROSTER','V1-LEGACY-ROSTER','${retainedPasswordHash}','','CORE_MEMBER','旧名单成员','成员','本科学生会','ACTIVE');`)
  runTemporarySql(`PRAGMA foreign_keys=ON;
    BEGIN IMMEDIATE;
    INSERT INTO users(name,student_no,login_name,password_hash,phone,role,post_name,identity_tag,organization,status)
    VALUES
      ('刘佳','24374189','24374189','${retainedPasswordHash}','','MINISTER','旧演示主席','主席','本科学生会','ACTIVE'),
      ('贾溪湍','25373171','25373171','${retainedPasswordHash}','','CORE_MEMBER','旧演示成员','成员','本科学生会','ACTIVE');

    UPDATE activities SET owner_user_id=(SELECT id FROM users WHERE student_no='24374189') WHERE id BETWEEN 101 AND 103;
    UPDATE tasks SET primary_assignee_id=(SELECT id FROM users WHERE student_no='25373171') WHERE id BETWEEN 201 AND 211;
    UPDATE task_participants
    SET user_id=(SELECT id FROM users WHERE student_no='25373171'),
        assigned_by=(SELECT id FROM users WHERE student_no='24374189')
    WHERE task_id BETWEEN 201 AND 211 AND user_id=(SELECT id FROM users WHERE student_no='24371504');
    INSERT INTO task_participants(task_id,user_id,division,is_primary,assigned_by)
    VALUES(201,(SELECT id FROM users WHERE student_no='24371504'),'冲突兼容目标行',0,
           (SELECT id FROM users WHERE student_no='22374245'));

    UPDATE submissions
    SET submitter_user_id=(SELECT id FROM users WHERE student_no='25373171'),
        reviewed_by=CASE WHEN reviewed_by IS NULL THEN NULL ELSE (SELECT id FROM users WHERE student_no='24374189') END
    WHERE id BETWEEN 301 AND 308;
    UPDATE submission_reviews SET reviewer_id=(SELECT id FROM users WHERE student_no='24374189')
    WHERE submission_id BETWEEN 301 AND 308 AND stage='主席部长复审';

    UPDATE work_hours
    SET user_id=(SELECT id FROM users WHERE student_no='25373171'),
        reviewed_by=CASE WHEN reviewed_by IS NULL THEN NULL ELSE (SELECT id FROM users WHERE student_no='24374189') END
    WHERE id BETWEEN 401 AND 408;
    INSERT INTO work_hours(
      id,task_id,user_id,hours,work_date,description,review_status,review_comment,reviewed_by,
      credited_hours,editor_credited_hours
    ) SELECT 9401,task_id,(SELECT id FROM users WHERE student_no='24371504'),hours,work_date,
             '工时唯一键冲突兼容目标行',review_status,review_comment,
             (SELECT id FROM users WHERE student_no='22374245'),credited_hours,editor_credited_hours
      FROM work_hours WHERE id=401;
    INSERT INTO work_hour_edit_logs(
      id,work_hour_id,editor_id,original_hours,new_hours,original_description,new_description,reason
    ) VALUES(9401,401,(SELECT id FROM users WHERE student_no='24374189'),1,2,'旧描述','新描述','验证旧编辑人迁移');
    INSERT INTO work_hour_appeals(
      id,work_hour_id,applicant_id,original_hours,requested_hours,reason,status,review_comment,reviewed_by,reviewed_at
    ) VALUES(9402,401,(SELECT id FROM users WHERE student_no='25373171'),2,2.5,'验证旧申诉人迁移','已通过','已处理',
             (SELECT id FROM users WHERE student_no='24374189'),CURRENT_TIMESTAMP);

    INSERT INTO notifications(user_id,task_id,type,title,message)
    VALUES
      ((SELECT id FROM users WHERE student_no='25373171'),201,'TASK_OVERDUE','旧账号通知','验证冲突删除'),
      ((SELECT id FROM users WHERE student_no='24371504'),201,'TASK_OVERDUE','新账号通知','验证冲突保留');
    INSERT INTO task_audit_logs(task_id,operator_id,action,details)
    VALUES(201,(SELECT id FROM users WHERE student_no='24374189'),'旧账号迁移测试','只存在于临时数据库');

    UPDATE calendar_entries SET assignee_name='贾溪湍' WHERE id BETWEEN 1001 AND 1005;
    UPDATE calendar_entries SET owner_name='刘佳',updated_by='刘佳' WHERE id=1005;
    UPDATE calendar_entries SET published_by='刘佳',published_by_role='MINISTER' WHERE id=1001;
    COMMIT;`)

  step('重启隔离后端并验证 V1 数据持续存在')
  await stopBackend()
  await startBackend()
  const persistedBootstrap = await expectSuccess('/api/dashboard/bootstrap')
  const persistedCoreMember = findUser(persistedBootstrap, coreMember.studentNo, 'CORE_MEMBER')
  assert(persistedCoreMember.id === coreMember.id, '名册重复同步后既有成员 ID 发生变化。')
  assert(persistedBootstrap.users.filter((user) => user.organization === '本科学生会').length === 40, '重启后本科学生会名册人数不正确。')
  assert(!persistedBootstrap.users.some((user) => user.studentNo === 'V1-LEGACY-ROSTER'), '旧名单账号不应继续出现在活动人员列表。')
  assert(runTemporarySql("SELECT status FROM users WHERE student_no='V1-LEGACY-ROSTER';") === 'INACTIVE', '旧名单账号未被软停用。')
  assert(runTemporarySql(`SELECT password_hash FROM users WHERE student_no='${coreMember.studentNo}';`) === retainedPasswordHash, '既有成员密码被名册同步重置。')
  assert(runTemporarySql("SELECT status FROM users WHERE student_no IN ('24374189','25373171') ORDER BY student_no;") === 'INACTIVE\nINACTIVE', '两名旧演示账号未保持软停用。')
  assert(
    runTemporarySql("SELECT COUNT(*) FROM system_metadata WHERE metadata_key='migration_known_legacy_personnel_redirect_v1';") === '1',
    '旧演示账号迁移版本标记缺失。',
  )
  const legacyReferenceCountSql = `
    WITH legacy(id) AS (SELECT id FROM users WHERE student_no IN ('24374189','25373171'))
    SELECT
      (SELECT COUNT(*) FROM managed_groups WHERE user_id IN legacy) +
      (SELECT COUNT(*) FROM user_groups WHERE user_id IN legacy) +
      (SELECT COUNT(*) FROM user_menu_permissions WHERE user_id IN legacy) +
      (SELECT COUNT(*) FROM activities WHERE owner_user_id IN legacy OR created_by IN legacy) +
      (SELECT COUNT(*) FROM tasks WHERE created_by IN legacy OR primary_assignee_id IN legacy) +
      (SELECT COUNT(*) FROM task_participants WHERE user_id IN legacy OR assigned_by IN legacy) +
      (SELECT COUNT(*) FROM submissions WHERE submitter_user_id IN legacy OR reviewed_by IN legacy OR counselor_reviewed_by IN legacy) +
      (SELECT COUNT(*) FROM submission_reviews WHERE reviewer_id IN legacy) +
      (SELECT COUNT(*) FROM work_hours WHERE user_id IN legacy OR reviewed_by IN legacy OR edited_by IN legacy) +
      (SELECT COUNT(*) FROM work_hour_edit_logs WHERE editor_id IN legacy) +
      (SELECT COUNT(*) FROM work_hour_appeals WHERE applicant_id IN legacy OR reviewed_by IN legacy) +
      (SELECT COUNT(*) FROM notifications WHERE user_id IN legacy) +
      (SELECT COUNT(*) FROM task_audit_logs WHERE operator_id IN legacy);`
  assert(runTemporarySql(legacyReferenceCountSql) === '0', '迁移后仍有业务外键指向旧演示账号。')
  assert(
    runTemporarySql("SELECT COUNT(*) FROM calendar_entries WHERE owner_name IN ('刘佳','贾溪湍') OR assignee_name IN ('刘佳','贾溪湍') OR published_by IN ('刘佳','贾溪湍') OR updated_by IN ('刘佳','贾溪湍');") === '0',
    '迁移后固定演示日历仍引用旧姓名。',
  )
  assert(
    runTemporarySql("SELECT COUNT(*) FROM task_participants p JOIN users u ON u.id=p.user_id WHERE p.task_id=201 AND u.student_no='24371504' AND p.is_primary=1;") === '1',
    '参与人唯一键冲突合并后董奕豪未保留为主负责人。',
  )
  assert(runTemporarySql('SELECT COUNT(*) FROM work_hours WHERE id=401;') === '0', '工时唯一键冲突时旧演示行未安全合并。')
  assert(
    runTemporarySql("SELECT u.student_no || '|' || l.work_hour_id FROM work_hour_edit_logs l JOIN users u ON u.id=l.editor_id WHERE l.id=9401;") === '22374245|9401',
    '工时冲突合并后编辑日志未迁移到替代账号与替代工时。',
  )
  assert(
    runTemporarySql("SELECT applicant.student_no || '|' || reviewer.student_no || '|' || appeal.work_hour_id FROM work_hour_appeals appeal JOIN users applicant ON applicant.id=appeal.applicant_id JOIN users reviewer ON reviewer.id=appeal.reviewed_by WHERE appeal.id=9402;") === '24371504|22374245|9401',
    '工时冲突合并后申诉关联未完整迁移。',
  )
  const retainedLogin = await expectSuccess('/api/auth/login', {
    method: 'POST',
    body: { account: coreMember.studentNo, password: retainedPassword },
  })
  assert(retainedLogin.success === true && retainedLogin.user?.id === coreMember.id, '保留密码后成员无法登录。')
  const retiredLogin = await expectSuccess('/api/auth/login', {
    method: 'POST',
    body: { account: 'V1-LEGACY-ROSTER', password: retainedPassword },
  })
  assert(retiredLogin.success === false && retiredLogin.user === null, '软停用的旧名单账号不应登录成功。')
  const persistedTask = persistedBootstrap.tasks.find((item) => item.id === taskId)
  assert(persistedTask?.publicationStatus === '已发布' && persistedTask.status === '已完成', '重启后任务发布或归档状态丢失。')
  assert(persistedTask.participants.length === 2, '重启后多参与人丢失。')
  assertNumberNear(persistedTask.performanceWeight, performanceWeight, '重启后绩效权重丢失')
  assert(persistedTask.reviewStage === '已通过', '重启后成果审核阶段丢失。')
  assert(persistedTask.archiveLink === 'https://example.test/archive/v1-smoke', '重启后归档链接丢失。')
  const persistedCrossGroupTask = persistedBootstrap.tasks.find((item) => item.id === overdueTaskId)
  assert(persistedCrossGroupTask?.groupName === temporaryGroupName, '重启后跨组分配结果丢失。')

  const persistedSubmissions = persistedBootstrap.submissions.filter((item) => item.taskId === taskId)
  assert(persistedSubmissions.length === 2, '重启后成果版本数量不正确。')
  assert(persistedSubmissions.some((item) => item.versionNo === 1 && item.status === '退回修改'), '重启后首版退回记录丢失。')
  assert(
    persistedSubmissions.some((item) => item.versionNo === 2 && item.status === '已通过' && item.counselorDecision === '未操作'),
    '重启后二审通过或辅导员默认状态丢失。',
  )

  const persistedHours = persistedBootstrap.workHours.filter((item) => item.taskId === taskId)
  assert(persistedHours.length === 2 && persistedHours.every((item) => item.reviewStatus === '已通过'), '重启后工时记录不正确。')
  const persistedCoreHour = persistedHours.find((item) => item.userId === coreMember.id)
  assertNumberNear(persistedCoreHour?.hours, 8, '重启后申诉修订工时丢失')
  assertNumberNear(persistedCoreHour?.creditedHours, 4, '重启后原填报人 50% 计入丢失')
  assertNumberNear(persistedCoreHour?.editorCreditedHours, 4, '重启后代改人 50% 计入丢失')
  assert(
    persistedCoreHour?.userStudentNo === coreMember.studentNo &&
      persistedCoreHour?.editedById === initialReviewer.id &&
      persistedCoreHour?.editorStudentNo === initialReviewer.studentNo,
    '重启后工时记录稳定身份字段丢失。',
  )
  const persistedAppeal = persistedBootstrap.workHourAppeals.find((item) => item.id === appeal.id)
  assert(persistedAppeal?.status === '已通过' && persistedAppeal.requestedHours === 8, '重启后工时申诉丢失。')
  assert(
    persistedBootstrap.calendarEntries.some((item) =>
      item.id === calendarEntryId && item.taskName === taskName && item.publishDate === linkedPublishDate),
    '重启后日期联动的日历投影丢失。',
  )
  for (const [notificationTaskId, type] of requiredNotifications) {
    assert(
      persistedBootstrap.notifications.some((item) => item.taskId === notificationTaskId && item.type === type),
      `重启后通知 ${type} 丢失。`,
    )
  }
  assertNumberNear(
    performanceItem(persistedBootstrap.reports, coreMember.id).weightedPerformance - baselineCore.weightedPerformance,
    4 * performanceWeight,
    '重启后骨干加权绩效丢失',
  )
  assert(runTemporarySql(`SELECT publish_date FROM tasks WHERE id=${taskId};`) === linkedPublishDate, '重启后任务日期联动值丢失。')

  step('再次重启验证旧演示账号迁移严格幂等')
  const legacyMigrationMarker = runTemporarySql(
    "SELECT metadata_value || '|' || updated_at FROM system_metadata WHERE metadata_key='migration_known_legacy_personnel_redirect_v1';",
  )
  await stopBackend()
  await startBackend()
  await expectSuccess('/api/dashboard/bootstrap')
  assert(runTemporarySql(legacyReferenceCountSql) === '0', '再次启动后旧演示账号业务外键重新出现。')
  assert(
    runTemporarySql("SELECT metadata_value || '|' || updated_at FROM system_metadata WHERE metadata_key='migration_known_legacy_personnel_redirect_v1';") === legacyMigrationMarker,
    '再次启动不应重写旧演示账号迁移版本标记。',
  )

  step('验证人员名册 Excel 导入的格式、权限与事务回滚边界')
  runTemporarySql(`INSERT INTO users(name,student_no,login_name,password_hash,phone,role,post_name,identity_tag,organization,status)
    VALUES
      ('研究生测试成员','27370001','27370001','${retainedPasswordHash}','13900001001','CORE_MEMBER','研究生会成员','成员','研究生会','ACTIVE'),
      ('测试辅导员','27370002','27370002','${retainedPasswordHash}','13900001002','COUNSELOR','测试辅导员','辅导员','学院','ACTIVE');`)

  const minimalValidRow = ['导入测试成员', '26370011', '', '13900000111', '', '', '宣传一部', '新闻组', '']
  const invalidHeaderWorkbook = createPersonnelWorkbook('invalid-header', [minimalValidRow], {
    headers: ['错误姓名', '学号', '性别', '联系方式', '微信号', '志愿者编号', '部门', '组别一', '组别二'],
  })
  await expectRejectedPersonnelImport(counselor.id, readFileSync(invalidHeaderWorkbook), 400)

  const duplicateStudentWorkbook = createPersonnelWorkbook('duplicate-student', [
    minimalValidRow,
    ['另一成员', '26370011', '', '13900000112', '', '', '宣传二部', '摄影组', ''],
  ])
  await expectRejectedPersonnelImport(counselor.id, readFileSync(duplicateStudentWorkbook), 400)

  const duplicateNameWorkbook = createPersonnelWorkbook('duplicate-name', [
    minimalValidRow,
    ['导入测试成员', '26370012', '', '13900000112', '', '', '宣传二部', '摄影组', ''],
  ])
  await expectRejectedPersonnelImport(counselor.id, readFileSync(duplicateNameWorkbook), 400)

  const duplicateVolunteerNoWorkbook = createPersonnelWorkbook('duplicate-volunteer-no', [
    ['编号重复甲', '26370015', '', '13900000117', '', 'V-DUP', '宣传一部', '新闻组', ''],
    ['编号重复乙', '26370016', '', '13900000118', '', 'V-DUP', '宣传二部', '摄影组', ''],
  ])
  await expectRejectedPersonnelImport(counselor.id, readFileSync(duplicateVolunteerNoWorkbook), 400)

  const authorizationWorkbook = createPersonnelWorkbook('authorization', [minimalValidRow])
  await expectRejectedPersonnelImport(coreMember.id, readFileSync(authorizationWorkbook), 403)
  await expectRejectedPersonnelImport(counselor.id, Buffer.from('PK\u0003\u0004broken-xlsx'), 400)
  await expectRejectedPersonnelImport(counselor.id, Buffer.alloc(2 * 1024 * 1024 + 1), 413)

  const counselorConflictWorkbook = createPersonnelWorkbook('counselor-conflict', [
    ['测试辅导员', '27370002', '', '13900000113', '', '', '宣传一部', '', ''],
  ])
  await expectRejectedPersonnelImport(counselor.id, readFileSync(counselorConflictWorkbook), 400)
  const otherOrganizationConflictWorkbook = createPersonnelWorkbook('other-organization-conflict', [
    ['研究生测试成员', '27370001', '', '13900000114', '', '', '宣传一部', '新闻组', ''],
  ])
  await expectRejectedPersonnelImport(counselor.id, readFileSync(otherOrganizationConflictWorkbook), 400)
  const otherOrganizationNameConflictWorkbook = createPersonnelWorkbook('other-organization-name-conflict', [
    ['研究生测试成员', '26370013', '', '13900000115', '', '', '宣传一部', '新闻组', ''],
  ])
  await expectRejectedPersonnelImport(counselor.id, readFileSync(otherOrganizationNameConflictWorkbook), 400)
  const crossOrganizationGroupWorkbook = createPersonnelWorkbook('cross-organization-group-conflict', [
    ['跨组织组测试成员', '26370014', '', '13900000116', '', '', '宣传一部', crossOrganizationGroupName, ''],
  ])
  await expectRejectedPersonnelImport(counselor.id, readFileSync(crossOrganizationGroupWorkbook), 400)

  const unsupportedTypeBefore = personnelDatabaseSignature()
  await expectFailure(`/api/organizations/personnel/import?operatorId=${counselor.id}`, {
    method: 'POST',
    rawBody: readFileSync(authorizationWorkbook),
    headers: { 'Content-Type': 'application/octet-stream' },
  }, 415)
  assert(personnelDatabaseSignature() === unsupportedTypeBefore, '错误 Content-Type 不应修改人员数据库。')

  step('覆盖导入有效名册并验证账号、角色、分组和软停用')
  const importedRows = [
    ['陈铭良', '22374245', '男', '13900000201', 'chenmingliang', 'V-001', '副主席', '', ''],
    ['董奕豪', '24371504', '男', '13900000202', 'dongyihao', 'V-002', '宣传一部副部长', '新媒体组', '摄影组'],
    ['导入新成员', '26370001', '女', '13900000203', 'new-member', 'V-003', '宣传一部', '新媒体组', '——'],
    ['导入负责人', '26370002', '女', '13900000204', 'new-manager', 'V-004', '宣传二部负责人', '', ''],
  ]
  const validWorkbook = createPersonnelWorkbook('valid-personnel-import', importedRows, { formattedBlankRow: 201 })
  const importResult = await expectSuccess(`/api/organizations/personnel/import?operatorId=${counselor.id}`, {
    method: 'POST',
    rawBody: readFileSync(validWorkbook),
    headers: { 'Content-Type': 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' },
  })
  assert(importResult.importedCount === 4, '格式化空白行不应计入导入人数。')
  assert(importResult.insertedCount === 2 && importResult.updatedCount === 2, '导入新增/更新人数统计不正确。')
  assert(importResult.deactivatedCount === 38, `导入软停用人数应为 38，实际为 ${importResult.deactivatedCount}。`)
  assert(
    importResult.roleCounts.MINISTER === 2
      && importResult.roleCounts.LEADER === 1
      && importResult.roleCounts.CORE_MEMBER === 1,
    '导入角色统计不正确。',
  )
  assert(importResult.groupNames.length === 1 && importResult.groupNames[0] === '新媒体组', '导入工作组统计不正确。')
  assert(importResult.warnings.some((warning) => warning.includes('组别二已忽略')), '副部长组别二应返回忽略提示。')

  const importedBootstrap = await expectSuccess('/api/dashboard/bootstrap')
  const retainedImportedUser = findUser(importedBootstrap, coreMember.studentNo, 'LEADER')
  const importedMember = findUser(importedBootstrap, '26370001', 'CORE_MEMBER')
  const importedManager = findUser(importedBootstrap, '26370002', 'MINISTER')
  assert(retainedImportedUser.id === coreMember.id, '覆盖导入后既有学号的用户 ID 未保留。')
  assert(retainedImportedUser.volunteerNo === 'V-002', '覆盖导入未更新既有成员志愿者编号。')
  assert(retainedImportedUser.phone === '13900000202', '覆盖导入未更新既有成员手机号。')
  assert(retainedImportedUser.managedGroups.join('|') === '新媒体组', '副部长仅应以组别一作为负责组。')
  assert(retainedImportedUser.groupIds.length === 0, '副部长不应保留普通成员分组关系。')
  assert(importedMember.groupIds.length === 1, '普通成员的“——”组别应按空值处理。')
  assert(importedMember.volunteerNo === 'V-003', '新成员志愿者编号未持久化。')
  assert(importedManager.groupIds.length === 0 && importedManager.managedGroups.length === 0, '负责人不应绑定工作组。')
  assert(importedManager.menuPermissions.includes('ORGANIZATION'), '新负责人应继承身份菜单权限。')
  assert(importedMember.menuPermissions.includes('ORGANIZATION'), '普通成员应获得组织层级查看权限。')
  assert(
    runTemporarySql(`SELECT COUNT(*) FROM users u
      LEFT JOIN user_menu_permissions p ON p.user_id=u.id AND p.permission_code='ORGANIZATION'
      WHERE u.status='ACTIVE' AND p.user_id IS NULL;`) === '0',
    '覆盖导入后兼容用户权限表也必须立即保留全员 ORGANIZATION 权限。',
  )
  assert(
    importedBootstrap.users.filter((user) => user.organization === '本科学生会').length === 4,
    '覆盖导入后本科学生会活动账号数量不正确。',
  )
  assert(!importedBootstrap.users.some((user) => user.studentNo === initialReviewer.studentNo), '移出名册的账号仍处于活动状态。')
  const importedHistoricalHour = importedBootstrap.workHours.find((item) => item.id === coreHour.id)
  assert(
    importedHistoricalHour?.userId === coreMember.id &&
      importedHistoricalHour.userStudentNo === coreMember.studentNo &&
      importedHistoricalHour.userVolunteerNo === 'V-002',
    '覆盖名册后历史工时未返回原填报人的最新稳定身份。',
  )
  assert(
    importedHistoricalHour?.editedById === initialReviewer.id &&
      importedHistoricalHour.editorStudentNo === initialReviewer.studentNo,
    '软停用代改人后历史工时未保留代改人稳定身份。',
  )
  assert(
    runTemporarySql(`SELECT status FROM users WHERE student_no='${initialReviewer.studentNo}';`) === 'INACTIVE',
    '移出名册的账号未软停用。',
  )
  assert(
    runTemporarySql(`SELECT
      (SELECT COUNT(*) FROM managed_groups WHERE user_id=(SELECT id FROM users WHERE student_no='${initialReviewer.studentNo}')) +
      (SELECT COUNT(*) FROM user_groups WHERE user_id=(SELECT id FROM users WHERE student_no='${initialReviewer.studentNo}')) +
      (SELECT COUNT(*) FROM user_menu_permissions WHERE user_id=(SELECT id FROM users WHERE student_no='${initialReviewer.studentNo}'));`) === '0',
    '软停用账号仍保留权限或分组关系。',
  )
  assert(runTemporarySql("SELECT organization FROM work_groups WHERE name='新媒体组';") === '本科学生会', '新工作组未正确 UPSERT。')
  assert(runTemporarySql("SELECT COUNT(*) FROM work_groups WHERE name='新闻组';") === '1', '导入不应删除仍被业务引用的旧工作组。')
  assert(runTemporarySql("SELECT metadata_value FROM system_metadata WHERE metadata_key='personnel_roster_source';") === 'xlsx-import', '导入来源标记缺失。')
  assert(
    runTemporarySql("SELECT metadata_value FROM system_metadata WHERE metadata_key='personnel_roster_imported_by_id';") === String(counselor.id),
    '导入操作人 ID 审计标记不正确。',
  )
  assert(
    runTemporarySql("SELECT metadata_value FROM system_metadata WHERE metadata_key='personnel_roster_imported_by_name';") === counselor.name,
    '导入操作人姓名审计标记不正确。',
  )

  const retainedImportedLogin = await expectSuccess('/api/auth/login', {
    method: 'POST',
    body: { account: coreMember.studentNo, password: retainedPassword },
  })
  assert(retainedImportedLogin.success === true && retainedImportedLogin.user?.id === coreMember.id, '导入覆盖后既有密码未保留。')
  const newMemberLogin = await expectSuccess('/api/auth/login', {
    method: 'POST',
    body: { account: '26370001', password: '123456' },
  })
  assert(newMemberLogin.success === true && newMemberLogin.user?.id === importedMember.id, '新增成员无法使用默认密码登录。')
  assert(newMemberLogin.user?.volunteerNo === 'V-003', '登录响应未返回志愿者编号。')
  const existingVolunteerConflictWorkbook = createPersonnelWorkbook('existing-volunteer-no-conflict', [
    ['编号冲突成员', '26370017', '', '13900000119', '', 'V-003', '宣传一部', '新媒体组', ''],
  ])
  await expectRejectedPersonnelImport(counselor.id, readFileSync(existingVolunteerConflictWorkbook), 400)
  const deactivatedLogin = await expectSuccess('/api/auth/login', {
    method: 'POST',
    body: { account: initialReviewer.studentNo, password: '123456' },
  })
  assert(deactivatedLogin.success === false && deactivatedLogin.user === null, '移出名册的账号不应继续登录。')

  step('重启后验证 Excel 覆盖名册持久化且不会被静态种子复原')
  await stopBackend()
  await startBackend()
  const importedAfterRestart = await expectSuccess('/api/dashboard/bootstrap')
  assert(
    importedAfterRestart.users.filter((user) => user.organization === '本科学生会').length === 4,
    '重启后 Excel 覆盖名册被静态种子改回。',
  )
  const retainedAfterRestart = findUser(importedAfterRestart, coreMember.studentNo, 'LEADER')
  const newMemberAfterRestart = findUser(importedAfterRestart, '26370001', 'CORE_MEMBER')
  assert(retainedAfterRestart.id === coreMember.id, '重启后既有成员 ID 发生变化。')
  assert(newMemberAfterRestart.id === importedMember.id, '重启后新增成员 ID 发生变化。')
  assert(newMemberAfterRestart.volunteerNo === 'V-003', '重启后新成员志愿者编号丢失。')
  assert(retainedAfterRestart.managedGroups.join('|') === '新媒体组', '重启后副部长负责组丢失。')
  const historicalHourAfterRestart = importedAfterRestart.workHours.find((item) => item.id === coreHour.id)
  assert(
    historicalHourAfterRestart?.userId === coreMember.id &&
      historicalHourAfterRestart.userVolunteerNo === 'V-002' &&
      historicalHourAfterRestart.editedById === initialReviewer.id &&
      historicalHourAfterRestart.editorStudentNo === initialReviewer.studentNo,
    '名册覆盖重启后历史工时身份字段丢失。',
  )
  assert(runTemporarySql('PRAGMA foreign_key_check;') === '', '人员名册导入后存在外键违规。')

  console.log('\n[V1] ✅ 全部 API 冒烟测试通过。')
  console.log(`[V1] 正式数据库未被使用：${protectedDatabasePath}`)
}

try {
  await runSmokeTest()
} catch (error) {
  console.error(`\n[V1] ❌ 冒烟测试失败：${error instanceof Error ? error.message : String(error)}`)
  if (serverLog.length) console.error(`\n[V1] 后端最近输出：\n${serverLog.join('')}`)
  process.exitCode = 1
} finally {
  await stopBackend()
  rmSync(temporaryRoot, { recursive: true, force: true })
}
