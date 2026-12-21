const { BrowserView, BrowserWindow, Menu, nativeImage, net } = require('electron')

const DEFAULT_MAX_TABS = 20
const TOAST_WIDTH = 240
const TOAST_HEIGHT = 40
const TOAST_DURATION_MS = 2000
const ICON_TIMEOUT_MS = 3000
const MAX_ICON_BYTES = 1024 * 1024
// guest 页面里的按键不会冒泡到外壳 DOM，这组 Ctrl 组合键在 tab 的 webContents 上直接拦
const SHORTCUT_KEYS = new Set(['t', 'w', 'Tab', '1', '2', '3', '4', '5', '6', '7', '8', '9'])

// Electron 22 没有 net.fetch，用 net.request 拉图标，超时或超限按失败处理
function fetchUrl(url, timeoutMs) {
  return new Promise((resolve, reject) => {
    const request = net.request({ url, redirect: 'follow' })
    const chunks = []
    let size = 0
    const timer = setTimeout(() => {
      request.abort()
      reject(new Error(`icon request timeout: ${url}`))
    }, timeoutMs)
    request.on('response', (response) => {
      if (response.statusCode < 200 || response.statusCode >= 300) {
        clearTimeout(timer)
        request.abort()
        reject(new Error(`icon request failed: ${response.statusCode}`))
        return
      }

      response.on('data', (chunk) => {
        size += chunk.length
        if (size > MAX_ICON_BYTES) {
          clearTimeout(timer)
          request.abort()
          reject(new Error('icon response too large'))
          return
        }
        chunks.push(chunk)
      })
      response.on('end', () => {
        clearTimeout(timer)
        resolve(Buffer.concat(chunks))
      })
      response.on('error', (error) => {
        clearTimeout(timer)
        reject(error)
      })
    })
    request.on('error', (error) => {
      clearTimeout(timer)
      reject(error)
    })
    request.end()
  })
}

/**
 * WindowModel：一个窗口的标签页模型，和浏览器进程持有 tab 一样放在主进程。
 * 每个 tab = 一个独立的 BrowserView（自己的 WebContents），生死与 DOM 无关；
 * 切换只是把激活的 view 挂到窗口最上层，不隐藏、不重载；关闭就销毁 WebContents。
 * BrowserView 画在窗口 DOM 之上，所以错误态 / 空态（DOM）要在把 view 摘掉之后才看得见。
 */
class WindowModel {
  constructor(window, { homeUrl, maxTabs = DEFAULT_MAX_TABS } = {}) {
    this.window = window
    this.homeUrl = homeUrl
    this.maxTabs = maxTabs
    this.tabs = []
    this.activeTabId = null
    this.initialTabPending = true
    this.nextId = 1
    this.contentBounds = null
    this.toast = null
    this.toastTimer = null
    this.iconCache = new Map()

    window.on('closed', () => {
      clearTimeout(this.toastTimer)
      // BrowserView 的 WebContents 不随窗口销毁，必须显式关掉，否则渲染进程泄漏
      for (const tab of this.tabs) this.destroyWebContents(tab)
      this.tabs = []
      this.activeTabId = null
    })
  }

  get activeTab() {
    return this.tabs.find((tab) => tab.id === this.activeTabId) || null
  }

  get full() {
    return this.tabs.length >= this.maxTabs
  }

  // 外壳用 ResizeObserver 上报的内容区矩形（窗口内容坐标 = DIP）
  setContentBounds(bounds) {
    this.contentBounds = bounds
    const active = this.activeTab
    if (active && this.isAttached(active)) active.view.setBounds(bounds)
    // 首个标签页等内容区尺寸就位再开，避免 view 第一帧出现在错误位置
    if (this.initialTabPending) {
      this.initialTabPending = false
      this.createTab()
    }
  }

  createTab(url = this.homeUrl) {
    if (this.full) {
      this.showLimitToast()
      return null
    }

    const view = new BrowserView({
      webPreferences: {
        contextIsolation: true,
        nodeIntegration: false,
        sandbox: true
      }
    })
    const tab = { id: this.nextId++, view, title: '', url, favicon: null, favicons: [], error: null, loading: true }

    this.bindWebContents(tab)
    this.tabs.push(tab)
    this.activate(tab.id)
    view.webContents.loadURL(url).catch(() => {
      // 失败由 did-fail-load 负责显示错误态
    })
    return tab
  }

  activate(tabId) {
    if (tabId === this.activeTabId || !this.tabs.some((tab) => tab.id === tabId)) return

    this.activeTabId = tabId
    this.syncViews()
    this.broadcast()
  }

  close(tabId) {
    const index = this.tabs.findIndex((tab) => tab.id === tabId)
    if (index === -1) return

    const [tab] = this.tabs.splice(index, 1)
    if (this.isAttached(tab)) this.window.removeBrowserView(tab.view)
    this.destroyWebContents(tab)

    if (this.tabs.length === 0) {
      this.activeTabId = null
      this.createTab()
    } else if (this.activeTabId === tabId) {
      this.activeTabId = this.tabs[Math.min(index, this.tabs.length - 1)].id
    }
    this.syncViews()
    this.broadcast()
  }

  retry(tabId) {
    const tab = this.tabs.find((item) => item.id === tabId)
    if (!tab) return

    tab.error = null
    tab.view.webContents.loadURL(tab.url).catch(() => {})
    this.syncViews()
    this.broadcast()
  }

  cycle(step) {
    if (this.tabs.length < 2) return
    const index = this.tabs.findIndex((tab) => tab.id === this.activeTabId)
    const next = (index + step + this.tabs.length) % this.tabs.length
    this.activate(this.tabs[next].id)
  }

  // Ctrl+T 新建、Ctrl+W 关闭、Ctrl+Tab / Ctrl+Shift+Tab 轮换、Ctrl+1~9 定位
  handleShortcut({ key, shift }) {
    if (key === 't') return this.createTab()
    if (key === 'w') return this.activeTab && this.close(this.activeTab.id)
    if (key === 'Tab') return this.cycle(shift ? -1 : 1)

    const index = key === '9' ? this.tabs.length - 1 : Number(key) - 1
    const target = this.tabs[index]
    if (target) this.activate(target.id)
  }

  // 达到上限时的提示：标签栏下方居中的小透明窗口，2 秒自动消失，不抢焦点。
  // BrowserView 盖在窗口 DOM 之上，toast 不能用外壳页面画，所以单独开一个小窗口
  showLimitToast() {
    const area = this.window.getContentBounds()
    const toast = new BrowserWindow({
      parent: this.window,
      frame: false,
      transparent: true,
      resizable: false,
      focusable: false,
      skipTaskbar: true,
      show: false,
      hasShadow: false,
      width: TOAST_WIDTH,
      height: TOAST_HEIGHT,
      webPreferences: { contextIsolation: true, nodeIntegration: false, sandbox: true }
    })
    const text = `最多打开 ${this.maxTabs} 个标签页`
    toast.loadURL(`data:text/html;charset=utf-8,${encodeURIComponent(
      `<body style="margin:0;background:transparent"><div style="margin:4px 8px;padding:8px 14px;border-radius:8px;background:#1f2937;color:#fff;font:13px 'Segoe UI','Microsoft YaHei',sans-serif;text-align:center;box-shadow:0 4px 16px rgba(0,0,0,.25)">${text}</div></body>`
    )}`)
    toast.setPosition(area.x + Math.round((area.width - TOAST_WIDTH) / 2), area.y + (this.contentBounds?.y || 38) + 4)
    toast.showInactive()

    clearTimeout(this.toastTimer)
    if (this.toast && !this.toast.isDestroyed()) this.toast.close()
    this.toast = toast
    this.toastTimer = setTimeout(() => {
      if (!toast.isDestroyed()) toast.close()
    }, TOAST_DURATION_MS)
  }

  // 菜单里的站点图标：16px NativeImage，按 URL 缓存；data: 直接解码，http(s) 用 net.request 拉，失败或超时就不显示
  loadMenuIcon(url) {
    if (!url) return Promise.resolve(undefined)
    if (this.iconCache.has(url)) return this.iconCache.get(url)

    const pending = this.fetchMenuIcon(url)
    this.iconCache.set(url, pending)
    return pending
  }

  async fetchMenuIcon(url) {
    try {
      const image = url.startsWith('data:')
        ? nativeImage.createFromDataURL(url)
        : nativeImage.createFromBuffer(await fetchUrl(url, ICON_TIMEOUT_MS))
      return image.isEmpty() ? undefined : image.resize({ width: 16, height: 16 })
    } catch {
      return undefined
    }
  }

  getTabIconUrls(tab) {
    const urls = []
    for (const url of tab.favicons || []) {
      if (typeof url === 'string' && !urls.includes(url)) urls.push(url)
    }
    if (tab.favicon && !urls.includes(tab.favicon)) urls.push(tab.favicon)

    try {
      const pageUrl = new URL(tab.url)
      if (pageUrl.protocol === 'http:' || pageUrl.protocol === 'https:') {
        const fallback = new URL('/favicon.ico', pageUrl.origin).href
        if (!urls.includes(fallback)) urls.push(fallback)
      }
    } catch {}

    return urls
  }

  async loadTabMenuIcon(tab) {
    const icons = await Promise.all(this.getTabIconUrls(tab).map((url) => this.loadMenuIcon(url)))
    return icons.find(Boolean)
  }

  primeMenuIcon(tab) {
    this.loadTabMenuIcon(tab).catch(() => {})
  }

  getSnapshot() {
    return {
      tabs: this.tabs.map(({ id, title, url, favicon, error, loading }) => ({ id, title, url, favicon, error, loading })),
      activeTabId: this.activeTabId,
      full: this.full
    }
  }

  // 所有标签页列表：原生菜单，radio 标记当前 tab，带站点图标；BrowserView 盖在窗口 DOM 之上，DOM 菜单会被盖住。
  // 菜单关闭后通知外壳恢复按钮状态（原生菜单抓走了鼠标输入，:hover 会卡住）
  async showList(position) {
    const icons = await Promise.all(this.tabs.map((tab) => this.loadTabMenuIcon(tab)))
    const items = this.tabs.length
      ? this.tabs.map((tab, index) => ({
          label: tab.title || tab.url || '新标签页',
          type: 'radio',
          checked: tab.id === this.activeTabId,
          icon: icons[index],
          click: () => this.activate(tab.id)
        }))
      : [{ label: '没有打开的标签页', enabled: false }]
    if (this.window.isDestroyed()) return

    Menu.buildFromTemplate(items).popup({
      window: this.window,
      x: position.x,
      y: position.y,
      callback: () => {
        if (!this.window.isDestroyed()) this.window.webContents.send('tab-list:closed')
      }
    })
  }

  // 只挂"激活且没有错误"的 view；其余从窗口摘掉（WebContents 保留，后台 tab 会被 Chromium 降频）
  syncViews() {
    for (const tab of this.tabs) {
      const shouldAttach = tab.id === this.activeTabId && !tab.error
      if (shouldAttach) {
        if (this.contentBounds) tab.view.setBounds(this.contentBounds)
        if (!this.isAttached(tab)) this.window.addBrowserView(tab.view)
        this.window.setTopBrowserView(tab.view)
      } else if (this.isAttached(tab)) {
        this.window.removeBrowserView(tab.view)
      }
    }
  }

  isAttached(tab) {
    return this.window.getBrowserViews().includes(tab.view)
  }

  destroyWebContents(tab) {
    // BrowserView 的 WebContents 没有所属窗口，close() 是空操作，必须 destroy()
    if (!tab.view.webContents.isDestroyed()) tab.view.webContents.destroy()
  }

  broadcast() {
    if (this.window.isDestroyed()) return

    const active = this.activeTab
    this.window.setTitle(active?.title ? `${active.title} - lijian-browser` : 'lijian-browser')
    this.window.webContents.send('tabs:changed', this.getSnapshot())
  }

  bindWebContents(tab) {
    const contents = tab.view.webContents

    contents.on('page-title-updated', (_event, title) => {
      tab.title = title || ''
      this.broadcast()
    })

    contents.on('page-favicon-updated', (_event, favicons) => {
      tab.favicons = favicons
      tab.favicon = favicons[0] || null
      this.broadcast()
      this.primeMenuIcon(tab)
    })

    // 记住页内跳转后的地址，失败重试时才回到用户最后所在的页面
    contents.on('did-navigate', (_event, url) => {
      tab.url = url
      tab.favicons = []
      tab.favicon = null
      tab.error = null
      this.syncViews()
      this.broadcast()
      this.primeMenuIcon(tab)
    })
    contents.on('did-navigate-in-page', (_event, url, isMainFrame) => {
      if (isMainFrame) tab.url = url
    })

    contents.on('did-start-loading', () => {
      tab.loading = true
      this.broadcast()
    })
    contents.on('did-stop-loading', () => {
      tab.loading = false
      this.broadcast()
    })

    contents.on('did-fail-load', (_event, errorCode, errorDescription, validatedURL, isMainFrame) => {
      // ERR_ABORTED(-3) 在重定向、用户取消时也会出现，不是真正的失败
      if (!isMainFrame || errorCode === -3) return
      tab.error = { code: errorCode, description: errorDescription, url: validatedURL }
      this.syncViews()
      this.broadcast()
    })

    // 页面自己 window.close() 之类导致 WebContents 没了，就把标签页收掉
    contents.on('destroyed', () => {
      if (!this.window.isDestroyed() && this.tabs.includes(tab)) this.close(tab.id)
    })

    contents.on('before-input-event', (event, input) => {
      if (input.type !== 'keyDown' || !input.control || input.alt || input.meta) return
      if (!SHORTCUT_KEYS.has(input.key)) return
      event.preventDefault()
      this.handleShortcut({ key: input.key, shift: input.shift })
    })

    // target=_blank / window.open 按浏览器习惯开新标签页，而不是新窗口
    contents.setWindowOpenHandler(({ url }) => {
      this.createTab(url)
      return { action: 'deny' }
    })
  }
}

module.exports = { WindowModel, DEFAULT_MAX_TABS }
