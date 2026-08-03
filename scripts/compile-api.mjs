import { mkdirSync, readdirSync, rmSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { spawnSync } from 'node:child_process'

const workspaceRoot = resolve('.')
const javaSourceRoot = resolve(workspaceRoot, 'api', 'src', 'main', 'java')
const outputDir = resolve(workspaceRoot, 'api', 'out')

function collectJavaFiles(dir) {
  const entries = readdirSync(dir, { withFileTypes: true })
  const files = []

  for (const entry of entries) {
    const entryPath = join(dir, entry.name)
    if (entry.isDirectory()) {
      files.push(...collectJavaFiles(entryPath))
      continue
    }
    if (entry.isFile() && entry.name.endsWith('.java')) {
      files.push(entryPath)
    }
  }

  return files
}

rmSync(outputDir, { recursive: true, force: true })
mkdirSync(outputDir, { recursive: true })

const javaFiles = collectJavaFiles(javaSourceRoot)

if (!javaFiles.length) {
  console.error('未找到可编译的 Java 源文件。')
  process.exit(1)
}

const result = spawnSync('javac', ['--release', '21', '-d', outputDir, ...javaFiles], {
  cwd: workspaceRoot,
  stdio: 'inherit',
})

if (result.error) {
  console.error(`调用 javac 失败：${result.error.message}`)
  process.exit(1)
}

process.exit(result.status ?? 0)
