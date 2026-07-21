import { existsSync, rmSync } from 'node:fs'
import { resolve } from 'node:path'

const dbPath = resolve('.', 'api', 'database', 'sqlite', 'media_center.db')

if (existsSync(dbPath)) {
  rmSync(dbPath, { force: true })
  console.log(`已删除数据库文件：${dbPath}`)
} else {
  console.log(`数据库文件不存在，无需删除：${dbPath}`)
}
