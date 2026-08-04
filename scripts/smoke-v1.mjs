import { spawn, spawnSync } from 'node:child_process'
import { existsSync, mkdtempSync, mkdirSync, readdirSync, rmSync } from 'node:fs'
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

async function startBackend() {
  serverLog.length = 0
  backendProcess = spawn('java', ['-cp', classesDirectory, 'org.sasee.nmc.MediaCenterApplication'], {
    cwd: workspaceRoot,
    env: {
      ...process.env,
      SASEE_NMC_DB_PATH: temporaryDatabasePath,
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
  assert(existsSync(temporaryDatabasePath), '后端启动后未生成指定的临时 SQLite 数据库。')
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

async function request(path, { method = 'GET', body } = {}) {
  const response = await fetch(`${baseUrl}${path}`, {
    method,
    headers: body === undefined ? undefined : { 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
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

function findUser(bootstrap, studentNo, role) {
  const user = bootstrap.users.find((candidate) => candidate.studentNo === studentNo)
  assert(user, `bootstrap 中缺少真实账号 ${studentNo}。`)
  assert(user.role === role, `${studentNo} 的身份应为 ${role}，实际为 ${user.role}。`)
  return user
}

function runTemporarySql(sql) {
  const resolvedDatabase = resolve(temporaryDatabasePath)
  assert(
    resolvedDatabase.startsWith(`${resolve(temporaryRoot)}/`) && resolvedDatabase !== protectedDatabasePath,
    '拒绝对非临时数据库执行冒烟测试 SQL。',
  )
  const result = spawnSync('sqlite3', [resolvedDatabase, sql], { cwd: workspaceRoot, encoding: 'utf8' })
  if (result.status !== 0) throw new Error(`临时数据库 SQL 执行失败：\n${result.stdout}${result.stderr}`)
  return result.stdout.trim()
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
  step(`启动随机端口隔离后端，数据库：${temporaryDatabasePath}`)
  await startBackend()

  step('仅向临时数据库补充同组织和异组织测试工作组')
  const temporaryGroupName = 'V1 临时跨组'
  const crossOrganizationGroupName = 'V1 临时异组织组'
  runTemporarySql(`INSERT INTO work_groups(id,name,organization) VALUES(99,'${temporaryGroupName}','本科学生会');`)
  runTemporarySql(`INSERT INTO work_groups(id,name,organization) VALUES(100,'${crossOrganizationGroupName}','研究生会');`)

  step('验证错误密码与七个真实账号登录')
  const invalidLogin = await expectSuccess('/api/auth/login', {
    method: 'POST',
    body: { account: '24373437', password: '错误密码' },
  })
  assert(invalidLogin.success === false && invalidLogin.user === null, '错误密码必须登录失败且不能返回用户。')
  const realAccounts = [
    ['ZY2403127', 'COUNSELOR'],
    ['ZB25233A1', 'COUNSELOR'],
    ['23373297', 'LEADER'],
    ['25373171', 'CORE_MEMBER'],
    ['24373437', 'MINISTER'],
    ['24374189', 'MINISTER'],
    ['24373471', 'MINISTER'],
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

  const counselor = findUser(bootstrap, 'ZY2403127', 'COUNSELOR')
  const secondCounselor = findUser(bootstrap, 'ZB25233A1', 'COUNSELOR')
  const leader = findUser(bootstrap, '23373297', 'LEADER')
  const coreMember = findUser(bootstrap, '25373171', 'CORE_MEMBER')
  const initialReviewer = findUser(bootstrap, '24373437', 'MINISTER')
  const secondReviewer = findUser(bootstrap, '24374189', 'MINISTER')
  const alternateMinister = findUser(bootstrap, '24373471', 'MINISTER')
  const activity = bootstrap.activities.find((item) => item.organization === '本科学生会')
  assert(activity?.id, 'bootstrap 中没有本科学生会活动。')
  assert(bootstrap.workGroups.some((group) => group.name === temporaryGroupName), '临时第二工作组未刷新到模型。')
  assert(
    bootstrap.activities.every((item) => /^\d{4}-\d{2}-\d{2}$/.test(item.plannedPublishTime) &&
      (!item.actualPublishTime || /^\d{4}-\d{2}-\d{2}$/.test(item.actualPublishTime))),
    '活动发布日期必须只精确到日。',
  )
  assert(bootstrap.organization.rolePermissions?.length === 4, 'bootstrap 应返回四类身份权限。')
  const ministerPermissions = bootstrap.organization.rolePermissions
    .find((item) => item.role === 'MINISTER')?.menuPermissions
  const counselorPermissions = bootstrap.organization.rolePermissions
    .find((item) => item.role === 'COUNSELOR')?.menuPermissions
  assert(ministerPermissions?.includes('CALENDAR') && ministerPermissions.includes('PUBLISH_TASK'), '主席部长缺少日历或建草稿权限。')
  assert(counselorPermissions?.includes('PUBLISH_TASK'), '辅导员缺少正式发布任务权限。')
  const ministerUsers = bootstrap.users.filter((user) => user.role === 'MINISTER')
  assert(ministerUsers.length === 3, '应只保留三名真实主席部长账号。')
  assert(
    ministerUsers.every((user) => JSON.stringify(user.menuPermissions) === JSON.stringify(ministerUsers[0].menuPermissions)),
    '同一身份成员必须继承相同菜单权限。',
  )

  step('验证活动发布日期拒绝时分并按日保存')
  await expectFailure('/api/activities', {
    method: 'POST',
    body: {
      title: '日期格式拒绝测试',
      organization: activity.organization,
      columnName: '测试栏目',
      status: '待发布',
      plannedPublishTime: '2030-08-10 18:00',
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
      plannedPublishTime: '2030-08-10',
      actualPublishTime: '2030-08-11',
      ownerName: counselor.name,
      summary: '活动发布日期只保存到日。',
      operatorId: counselor.id,
    },
  })
  assert(datedActivity.plannedPublishTime === '2030-08-10', '活动计划发布日期保存精度不正确。')
  assert(datedActivity.actualPublishTime === '2030-08-11', '活动实际发布日期保存精度不正确。')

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

  step('验证辅导员只分配工作组，主席部长可任意选组与执行人')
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
  const counselorGrouped = await expectSuccess(`/api/tasks/${overdueTaskId}/assignment`, {
    method: 'PATCH',
    body: { groupName: temporaryGroupName, operatorId: counselor.id },
  })
  assert(counselorGrouped.groupName === temporaryGroupName, '辅导员应可选择工作组。')
  assert(counselorGrouped.participants.length === 0, '辅导员只分组时不应产生执行人。')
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
  assert(ministerCrossGroupAssigned.groupName === temporaryGroupName, '主席部长应能选择任意已维护工作组。')
  assert(ministerCrossGroupAssigned.participants[0]?.userId === alternateMinister.id, '跨组执行人保存失败。')
  await expectFailure(`/api/tasks/${overdueTaskId}/publish`, {
    method: 'POST',
    body: { publishDate: localDate(), operatorId: initialReviewer.id },
  }, 403)
  const publishedCrossGroup = await expectSuccess(`/api/tasks/${overdueTaskId}/publish`, {
    method: 'POST',
    body: { publishDate: localDate(), operatorId: counselor.id },
  })
  assert(publishedCrossGroup.task?.publicationStatus === '已发布', '辅导员未能发布跨组草稿。')
  await expectFailure('/api/tasks/publish', {
    method: 'POST',
    body: { activityId: activity.id, publishDate: localDate(), taskName: '禁止辅导员直接建正式任务', operatorId: counselor.id },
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
  assert(taskId, '创建主流程草稿后未返回任务编号。')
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

  step('验证部长不得正式发布，辅导员发布后自动生成日历')
  await expectFailure(`/api/tasks/${taskId}/publish`, {
    method: 'POST',
    body: { publishDate: localDate(1), operatorId: initialReviewer.id },
  }, 403)
  const published = await expectSuccess(`/api/tasks/${taskId}/publish`, {
    method: 'POST',
    body: { publishDate: localDate(1), operatorId: counselor.id },
  })
  assert(published.task?.publicationStatus === '已发布', '辅导员发布后任务状态不正确。')
  assert(published.calendarEntry?.taskName === taskName, '正式发布未自动生成对应日历。')
  const calendarEntryId = published.calendarEntry?.id
  assert(calendarEntryId, '正式发布后未返回日历编号。')

  step('验证日历只接受日期，并联动更新任务预计发布日期')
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
      runTemporarySql(`SELECT publish_date FROM calendar_entries WHERE id=${calendarEntryId};`) === linkedPublishDate,
    '日历日期未同时联动到任务和日历记录。',
  )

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
  const taskAfterReview = (await expectSuccess('/api/tasks')).find((item) => item.id === taskId)
  assert(taskAfterReview?.status === '待填报工时', '成果二审通过后未进入待填报工时。')

  step('验证辅导员默认不阻塞，工时可直接提交并紧急代改')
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
  assert(coreHour.reviewStatus === '待审核', '辅导员未操作时应能直接填报工时。')
  await expectFailure(`/api/submissions/${revisedSubmission.id}/review`, {
    method: 'PATCH',
    body: { decision: '不通过', comment: '已有工时后不得反向退回。', operatorId: counselor.id },
  }, 400)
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

  step('验证成果提交人不得自审、辅导员可选待定不阻断')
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
  const optionalDecision = await expectSuccess(`/api/submissions/${crossSubmission.id}/review`, {
    method: 'PATCH',
    body: { decision: '待定', comment: '记录待定意见，不阻断归档。', operatorId: counselor.id },
  })
  assert(optionalDecision.counselorDecision === '待定', '辅导员待定意见未保存。')
  assert(optionalDecision.reviews?.length === 3, '辅导员可选意见未加入审核历史。')
  await expectFailure(`/api/submissions/${crossSubmission.id}/review`, {
    method: 'PATCH',
    body: { decision: '通过', comment: '辅导员可选决定只能提交一次。', operatorId: secondCounselor.id },
  }, 400)
  const crossReadyTask = (await expectSuccess('/api/tasks')).find((item) => item.id === overdueTaskId)
  assert(crossReadyTask?.status === '待整理归档', '辅导员待定不应阻断无工时任务归档。')
  await expectSuccess(`/api/tasks/${overdueTaskId}/archive`, {
    method: 'POST',
    body: { archiveLink: 'https://example.test/archive/cross-v1', archiveTitle: '跨组任务归档', operatorId: initialReviewer.id },
  })

  step('验证主要负责人填写原因后重开任务并提交新版本')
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

  step('重启隔离后端并验证 V1 数据持续存在')
  await stopBackend()
  await startBackend()
  const persistedBootstrap = await expectSuccess('/api/dashboard/bootstrap')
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
  const persistedCoreHour = persistedHours.find((item) => item.userName === coreMember.name)
  assertNumberNear(persistedCoreHour?.hours, 8, '重启后申诉修订工时丢失')
  assertNumberNear(persistedCoreHour?.creditedHours, 4, '重启后原填报人 50% 计入丢失')
  assertNumberNear(persistedCoreHour?.editorCreditedHours, 4, '重启后代改人 50% 计入丢失')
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
