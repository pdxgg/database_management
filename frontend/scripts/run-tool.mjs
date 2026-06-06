import { existsSync } from 'node:fs'
import { spawnSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { dirname, resolve } from 'node:path'

const projectDirectory = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const [tool, ...args] = process.argv.slice(2)

const tools = {
  vite: 'node_modules/vite/bin/vite.js',
  'vue-tsc': 'node_modules/vue-tsc/bin/vue-tsc.js'
}

if (!tools[tool]) {
  console.error(`Unsupported frontend tool: ${tool ?? ''}`)
  process.exit(1)
}

const homebrewNode = '/opt/homebrew/bin/node'
const isCodexNode = process.platform === 'darwin' && process.execPath.includes('/Applications/Codex.app/')
const nodeExecutable = isCodexNode && existsSync(homebrewNode) ? homebrewNode : process.execPath
const toolPath = resolve(projectDirectory, tools[tool])

if (!existsSync(toolPath)) {
  console.error('Frontend dependencies are missing. Run npm install first.')
  process.exit(1)
}

if (isCodexNode && nodeExecutable === homebrewNode) {
  console.log(`Using Homebrew Node for ${tool}: ${homebrewNode}`)
}

const result = spawnSync(nodeExecutable, [toolPath, ...args], {
  cwd: projectDirectory,
  env: process.env,
  stdio: 'inherit'
})

if (result.error) {
  console.error(result.error.message)
  process.exit(1)
}

process.exit(result.status ?? 1)
