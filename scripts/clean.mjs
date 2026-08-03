import { rmSync } from 'node:fs'
import { resolve } from 'node:path'

const generatedDirectories = [
  resolve('.', 'dist'),
  resolve('.', 'api', 'out'),
  resolve('.', 'api', 'target'),
]

for (const directory of generatedDirectories) {
  rmSync(directory, { recursive: true, force: true })
}

console.log('已清理前端与后端构建产物。')
