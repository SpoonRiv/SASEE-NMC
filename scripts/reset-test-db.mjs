import { copyFileSync, existsSync, mkdirSync, rmSync } from 'node:fs'
import { resolve } from 'node:path'

const confirmationFlag = '--confirm-test-reset'

if (!process.argv.includes(confirmationFlag)) {
  console.error(`该命令仅用于开发测试，会清空当前数据库。请添加 ${confirmationFlag} 明确确认。`)
  process.exitCode = 1
} else {
  const dbPath = resolve('.', 'api', 'database', 'sqlite', 'media_center.db')
  const backupDirectory = resolve('.', 'api', 'database', 'backups')

  if (existsSync(dbPath)) {
    const timestamp = new Date().toISOString().replaceAll(':', '-').replaceAll('.', '-')
    const backupPath = resolve(backupDirectory, `media_center-before-test-reset-${timestamp}.db`)
    mkdirSync(backupDirectory, { recursive: true })
    copyFileSync(dbPath, backupPath)
    rmSync(dbPath, { force: true })
    console.log(`测试数据库已备份到：${backupPath}`)
    console.log(`测试数据库已删除：${dbPath}`)
  } else {
    console.log(`数据库文件不存在，无需删除：${dbPath}`)
  }
}
