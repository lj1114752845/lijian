const fs = require('node:fs')
const path = require('node:path')
const { execFileSync } = require('node:child_process')

const root = path.resolve(__dirname, '..')
const releaseDir = path.join(root, 'release')
const buildDir = path.join(releaseDir, 'win-unpacked')
const appDir = path.join(releaseDir, 'lijian-browser')
const shortcutDir = path.join(appDir, 'shortcuts')
const iconDir = path.join(shortcutDir, 'shortcut-icons')
const executable = path.join(appDir, 'lijian-browser.exe')

if (!fs.existsSync(path.join(buildDir, 'lijian-browser.exe'))) {
  throw new Error('未找到 electron-builder 的免安装构建目录。')
}

fs.rmSync(appDir, { recursive: true, force: true })
fs.renameSync(buildDir, appDir)
fs.mkdirSync(iconDir, { recursive: true })

fs.copyFileSync(path.join(root, 'config.json'), path.join(appDir, 'config.json'))

for (const file of ['create-shortcuts.cmd', 'create-shortcuts.ps1']) {
  fs.copyFileSync(path.join(root, 'shortcuts', file), path.join(appDir, file))
}

for (const file of fs.readdirSync(path.join(root, 'shortcuts', 'shortcut-icons'))) {
  if (file.toLowerCase().endsWith('.ico')) {
    fs.copyFileSync(path.join(root, 'shortcuts', 'shortcut-icons', file), path.join(iconDir, file))
  }
}

fs.rmSync(path.join(releaseDir, 'builder-debug.yml'), { force: true })

execFileSync('powershell.exe', [
  '-NoProfile',
  '-ExecutionPolicy',
  'Bypass',
  '-File',
  path.join(appDir, 'create-shortcuts.ps1')
], { stdio: 'inherit' })

function directorySize(directory) {
  return fs.readdirSync(directory, { withFileTypes: true }).reduce((size, entry) => {
    const entryPath = path.join(directory, entry.name)
    return size + (entry.isDirectory() ? directorySize(entryPath) : fs.statSync(entryPath).size)
  }, 0)
}

const executableSize = fs.statSync(executable).size
const totalSize = directorySize(appDir)
console.log(`App directory: ${appDir}`)
console.log(`Executable: ${(executableSize / 1024 / 1024).toFixed(2)} MiB (${executableSize} bytes)`)
console.log(`App directory total: ${(totalSize / 1024 / 1024).toFixed(2)} MiB (${totalSize} bytes)`)
console.log(`Release total: ${(directorySize(releaseDir) / 1024 / 1024).toFixed(2)} MiB (${directorySize(releaseDir)} bytes)`)
