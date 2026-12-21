const { app, BrowserWindow, ipcMain, screen } = require('electron')
const fs = require('node:fs')
const path = require('node:path')
const { pathToFileURL } = require('node:url')
const { WindowModel, DEFAULT_MAX_TABS } = require('./window-model')

const DEFAULT_HOME_URL = pathToFileURL(path.join(__dirname, 'renderer', 'index.html')).href
// 窗口 webContents.id → 该窗口的标签页模型；所有 tab 相关 IPC 都按 event.sender 找到对应窗口
const models = new Map()

function normalizeHomeUrl(value) {
  if (typeof value !== 'string' || !value.trim()) return DEFAULT_HOME_URL

  try {
    const url = new URL(value.trim())
    return ['http:', 'https:', 'file:'].includes(url.protocol) ? url.href : DEFAULT_HOME_URL
  } catch {
    return DEFAULT_HOME_URL
  }
}

function loadAppConfig() {
  const fallback = { homeUrl: DEFAULT_HOME_URL, maxTabs: DEFAULT_MAX_TABS, shortcuts: [] }
  // 便携版运行在临时解压目录，外置配置要从启动器所在目录读取。
  const executableDir = process.env.PORTABLE_EXECUTABLE_DIR || path.dirname(process.execPath)
  const configPaths = app.isPackaged
    ? [path.join(executableDir, 'config.json'), path.join(__dirname, '..', 'config.json')]
    : [path.join(__dirname, '..', 'config.json')]

  for (const configPath of configPaths) {
    try {
      const config = JSON.parse(fs.readFileSync(configPath, 'utf8'))
      return {
        homeUrl: normalizeHomeUrl(config.homeUrl),
        maxTabs: Number.isInteger(config.maxTabs) && config.maxTabs > 0 ? config.maxTabs : DEFAULT_MAX_TABS,
        shortcuts: Array.isArray(config.shortcuts) ? config.shortcuts : []
      }
    } catch {}
  }

  return fallback
}

// 支持 lijian-browser.exe https://qc/、--url https://qc/ 和 --url=https://qc/
function readStartUrl(argv) {
  for (let index = 0; index < argv.length; index++) {
    const arg = argv[index]
    const candidate = arg === '--url' ? argv[index + 1] : arg.startsWith('--url=') ? arg.slice(6) : arg
    if (typeof candidate !== 'string' || !/^https?:\/\//i.test(candidate.trim())) continue

    try {
      const url = new URL(candidate.trim())
      if (url.protocol === 'http:' || url.protocol === 'https:') return url.href
    } catch {}
  }

  return null
}

function collectTrustedHttpOrigins(config, argv) {
  const origins = new Set()
  const add = (value) => {
    if (typeof value !== 'string' || !value.trim()) return
    try {
      const url = new URL(value.trim())
      if (url.protocol === 'http:') origins.add(url.origin)
    } catch {}
  }

  add(config.homeUrl)
  for (const shortcut of config.shortcuts) add(shortcut && shortcut.url)
  add(readStartUrl(argv))
  return [...origins]
}

function readOption(argv, name) {
  for (let index = 0; index < argv.length; index++) {
    const arg = argv[index]
    if (arg === name) return argv[index + 1] || null
    if (arg.startsWith(`${name}=`)) return arg.slice(name.length + 1) || null
  }
  return null
}

function readProfileId(argv) {
  const value = readOption(argv, '--profile-id')
  return value && /^[a-z0-9][a-z0-9_-]{0,63}$/i.test(value) ? value : 'default'
}

function readIconPath(argv) {
  const value = readOption(argv, '--icon')
  if (!value) return null
  const iconPath = path.resolve(value)
  return path.extname(iconPath).toLowerCase() === '.ico' ? iconPath : null
}

const profileId = readProfileId(process.argv)
const windowIconPath = readIconPath(process.argv) || path.join(__dirname, 'renderer', 'assets', 'icon.ico')

if (process.platform === 'win32') {
  app.setAppUserModelId(profileId === 'default' ? 'com.lijian.browser' : `com.lijian.browser.profile.${profileId}`)
}

// 每个快捷方式使用独立 userData，Electron 的单实例锁也会按 profile 隔离。
const profileUserData = profileId === 'default'
  ? app.getPath('userData')
  : path.join(app.getPath('userData'), 'profiles', profileId)
app.setPath('userData', profileUserData)

const appConfig = loadAppConfig()
// Chromium 只在安全上下文暴露麦克风/摄像头；内网 HTTP 页面按配置来源放行。
const trustedHttpOrigins = collectTrustedHttpOrigins(appConfig, process.argv)
if (trustedHttpOrigins.length > 0) {
  app.commandLine.appendSwitch('unsafely-treat-insecure-origin-as-secure', trustedHttpOrigins.join(','))
}

function createWindow(homeUrl, maxTabs = DEFAULT_MAX_TABS) {
  const { workArea } = screen.getPrimaryDisplay()
  const window = new BrowserWindow({
    width: Math.max(720, Math.round((workArea.width * 2) / 3)),
    height: Math.max(480, Math.round((workArea.height * 2) / 3)),
    minWidth: 720,
    minHeight: 480,
    show: false,
    frame: false,
    icon: windowIconPath,
    backgroundColor: '#eef2f7',
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true
    }
  })

  const model = new WindowModel(window, { homeUrl, maxTabs })
  const key = window.webContents.id
  models.set(key, model)
  window.on('closed', () => models.delete(key))

  // 外壳只有标题栏 / 标签栏 / 空态 / 错误态，页面内容全部在 BrowserView 里
  window.loadFile(path.join(__dirname, 'renderer', 'shell.html'))
  window.once('ready-to-show', () => window.show())
  return window
}

app.on('second-instance', (event, argv) => {
  // 同一 profile 的重复启动复用已有进程，不同快捷方式由独立 userData 各自启动。
  createWindow(readStartUrl(argv) || appConfig.homeUrl, appConfig.maxTabs)
})

const gotLock = app.requestSingleInstanceLock()
if (!gotLock) {
  app.quit()
} else {
  app.whenReady().then(() => {
    const modelOf = (event) => models.get(event.sender.id) || null
    const isValidId = (value) => typeof value === 'number' && Number.isInteger(value)

    ipcMain.on('window:minimize', (event) => {
      BrowserWindow.fromWebContents(event.sender)?.minimize()
    })

    ipcMain.on('window:toggle-maximize', (event) => {
      const window = BrowserWindow.fromWebContents(event.sender)
      if (!window) return

      if (window.isMaximized()) {
        window.unmaximize()
      } else {
        window.maximize()
      }
    })

    ipcMain.on('window:close', (event) => {
      BrowserWindow.fromWebContents(event.sender)?.close()
    })

    ipcMain.handle('tabs:create', (event) => {
      modelOf(event)?.createTab()
    })

    ipcMain.handle('tabs:activate', (event, tabId) => {
      if (isValidId(tabId)) modelOf(event)?.activate(tabId)
    })

    ipcMain.handle('tabs:close', (event, tabId) => {
      if (isValidId(tabId)) modelOf(event)?.close(tabId)
    })

    ipcMain.handle('tabs:retry', (event, tabId) => {
      if (isValidId(tabId)) modelOf(event)?.retry(tabId)
    })

    // 标签页列表（原生菜单）在按钮下方的弹出位置，坐标为窗口内容坐标
    ipcMain.handle('tabs:show-list', (event, position) => {
      if (position && isValidId(position.x) && isValidId(position.y)) modelOf(event)?.showList(position)
    })

    // 外壳自身有焦点时（比如刚点过标签栏）的快捷键；guest 页面里的由 WindowModel 在 webContents 上直接处理
    ipcMain.on('tab-shortcut', (event, payload) => {
      if (payload && typeof payload.key === 'string') modelOf(event)?.handleShortcut(payload)
    })

    ipcMain.on('layout:content-bounds', (event, bounds) => {
      if (
        bounds &&
        [bounds.x, bounds.y, bounds.width, bounds.height].every((n) => typeof n === 'number' && Number.isFinite(n))
      ) {
        modelOf(event)?.setContentBounds(bounds)
      }
    })

    createWindow(readStartUrl(process.argv) || appConfig.homeUrl, appConfig.maxTabs)

    app.on('activate', () => {
      if (BrowserWindow.getAllWindows().length === 0) {
        createWindow(appConfig.homeUrl, appConfig.maxTabs)
      }
    })
  })

  app.on('window-all-closed', () => {
    if (process.platform !== 'darwin') {
      app.quit()
    }
  })
}

module.exports = { loadAppConfig, readStartUrl }
