const tabStrip = document.querySelector('#tab-strip')
const tabListButton = document.querySelector('#tab-list-button')
const emptyNewTabButton = document.querySelector('#empty-new-tab')
const emptyState = document.querySelector('#empty-state')
const errorState = document.querySelector('#error-state')
const errorMessage = document.querySelector('#error-message')
const retryButton = document.querySelector('#retry-button')
const closeErrorTabButton = document.querySelector('#close-error-tab')
const loadingBar = document.querySelector('#loading-bar')
const contentArea = document.querySelector('#content-area')

// 标签页模型在主进程（WindowModel），这里只保存最近一次快照用于重绘
let snapshot = { tabs: [], activeTabId: null, full: false }

function activeTab() {
  return snapshot.tabs.find((tab) => tab.id === snapshot.activeTabId) || null
}

function render() {
  renderTabStrip()
  renderStates()
}

// 没有站点图标（或图标加载失败）时显示的地球图标，和浏览器一致
const GLOBE_ICON = `
  <svg viewBox="0 0 24 24" aria-hidden="true">
    <circle cx="12" cy="12" r="9" />
    <path d="M3 12h18" />
    <ellipse cx="12" cy="12" rx="4" ry="9" />
  </svg>
`

// 有 favicon 只放 <img>，加载失败才换成地球；两个图标不能叠在一起
function createTabIcon(favicon) {
  const icon = document.createElement('span')
  icon.className = 'tab-icon'

  if (!favicon) {
    icon.innerHTML = GLOBE_ICON
    return icon
  }

  const image = document.createElement('img')
  image.alt = ''
  image.addEventListener('error', () => {
    icon.innerHTML = GLOBE_ICON
  }, { once: true })
  image.src = favicon
  icon.append(image)
  return icon
}

// 新开 tab 从 0 宽展开；关闭动画：先收拢淡出，再真正发 closeTab
const closingTabIds = new Set()
const openingTabIds = new Set()
const TAB_ANIMATION_MS = 180

// 按 tab id 复用 DOM 元素：加载过程中主进程会连发多个快照（loading / 标题 / favicon），
// 整条重建会让开合动画反复重放，所以只给新 id 建元素、其余原地更新
const tabElements = new Map()

function requestCloseTab(tabId) {
  if (closingTabIds.has(tabId)) return
  closingTabIds.add(tabId)
  tabElements.get(tabId)?.classList.add('is-closing')
  setTimeout(() => window.browserShell.closeTab(tabId), TAB_ANIMATION_MS)
}

function createTabElement(tab) {
  const element = document.createElement('div')
  element.dataset.tabId = String(tab.id)
  element.setAttribute('role', 'tab')
  element.innerHTML = `
    <span class="tab-title"></span>
    <button class="tab-close" type="button" aria-label="关闭标签页" title="关闭标签页">
      <svg viewBox="0 0 24 24" aria-hidden="true">
        <path d="m8 8 8 8M16 8l-8 8" />
      </svg>
    </button>
  `
  element.prepend(createTabIcon(null))
  element.addEventListener('click', () => window.browserShell.activateTab(tab.id))
  // 滚轮键（中键）点击关闭，浏览器习惯；auxclick 只在非左键时触发
  element.addEventListener('auxclick', (event) => {
    if (event.button !== 1) return
    event.preventDefault()
    requestCloseTab(tab.id)
  })
  element.addEventListener('keydown', (event) => {
    if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault()
      window.browserShell.activateTab(tab.id)
    }
  })
  element.querySelector('.tab-close').addEventListener('click', (event) => {
    event.stopPropagation()
    requestCloseTab(tab.id)
  })
  return element
}

function updateTabElement(element, tab) {
  const isActive = tab.id === snapshot.activeTabId
  const keep = (name) => (element.classList.contains(name) ? ` ${name}` : '')
  element.className = `tab${isActive ? ' is-active' : ''}${closingTabIds.has(tab.id) ? ' is-closing' : keep('is-closing')}${keep('is-opening')}`
  element.setAttribute('aria-selected', String(isActive))
  element.tabIndex = isActive ? 0 : -1
  element.querySelector('.tab-title').textContent = tab.title || tab.url || '新标签页'

  const favicon = tab.favicon || ''
  if (element.dataset.favicon !== favicon) {
    element.dataset.favicon = favicon
    element.querySelector('.tab-icon').replaceWith(createTabIcon(tab.favicon))
  }
}

function renderTabStrip() {
  const alive = new Set(snapshot.tabs.map((tab) => tab.id))
  for (const [id, element] of tabElements) {
    if (!alive.has(id)) {
      element.remove()
      tabElements.delete(id)
    }
  }

  // 按快照顺序就位：已存在的元素只移动 / 更新，不重建
  let cursor = tabStrip.firstChild
  for (const tab of snapshot.tabs) {
    let element = tabElements.get(tab.id)
    if (!element) {
      element = createTabElement(tab)
      tabElements.set(tab.id, element)
      if (openingTabIds.has(tab.id)) element.classList.add('is-opening')
    }
    if (element === cursor) {
      cursor = element.nextSibling
    } else {
      tabStrip.insertBefore(element, cursor)
    }
    updateTabElement(element, tab)
  }

  // 宽度不够时标签栏可横向滚动，把激活的滚到可见；不滚动时无副作用
  tabElements.get(snapshot.activeTabId)?.scrollIntoView({ block: 'nearest', inline: 'nearest' })

  // 新 tab 先以 0 宽渲染，下一帧去掉 is-opening 让 transition 展开（两帧确保初始样式已提交）
  if (openingTabIds.size) {
    const opening = [...openingTabIds]
    openingTabIds.clear()
    requestAnimationFrame(() => {
      requestAnimationFrame(() => {
        for (const id of opening) tabElements.get(id)?.classList.remove('is-opening')
      })
    })
  }
}

function renderStates() {
  const current = activeTab()

  emptyState.hidden = snapshot.tabs.length > 0
  errorState.hidden = !current?.error
  if (current?.error) {
    errorMessage.textContent = `${current.error.description}（${current.error.code}）\n${current.error.url}`
  }
  loadingBar.hidden = !current?.loading
}

// 原生菜单的实际宽度弹出前拿不到，用 canvas 按系统菜单字体量最长标题来估
const MENU_FONT = '12px "Segoe UI", "Microsoft YaHei", sans-serif'
const MENU_CHROME_WIDTH = 24 + 36 + 16 // 文本左右留白 + radio 列 + 边框余量
const MENU_RIGHT_GAP = 8

function estimateMenuWidth() {
  const context = document.createElement('canvas').getContext('2d')
  context.font = MENU_FONT
  const widest = snapshot.tabs.reduce((max, tab) => Math.max(max, context.measureText(tab.title || tab.url || '新标签页').width), 0)
  return Math.round(Math.max(widest, 96) + MENU_CHROME_WIDTH)
}

tabListButton.addEventListener('click', () => {
  if (tabListButton.classList.contains('is-open')) return
  tabListButton.classList.add('is-open')
  const menuWidth = estimateMenuWidth()
  const tabBarBottom = tabStrip.getBoundingClientRect().bottom
  window.browserShell.showTabList({
    x: Math.max(MENU_RIGHT_GAP, Math.round(window.innerWidth - menuWidth - MENU_RIGHT_GAP)),
    y: Math.round(tabBarBottom)
  })
})

// 菜单关闭：去掉按下态；原生菜单抓走了鼠标输入，:hover 会卡住，用 pointer-events 短暂关掉逼 Chromium 重算 hover
window.browserShell.onTabListClosed(() => {
  tabListButton.classList.remove('is-open')
  tabListButton.style.pointerEvents = 'none'
  requestAnimationFrame(() => {
    tabListButton.style.pointerEvents = ''
  })
})

// 没有加号按钮：Ctrl+T 新建。标签栏空白区是系统拖拽区（拖拽区不派发 DOM 双击事件，双击 = 最大化/还原）
emptyNewTabButton.addEventListener('click', () => window.browserShell.createTab())
retryButton.addEventListener('click', () => activeTab() && window.browserShell.retryTab(activeTab().id))
closeErrorTabButton.addEventListener('click', () => activeTab() && window.browserShell.closeTab(activeTab().id))

// Ctrl+T 新建、Ctrl+W 关闭、Ctrl+Tab / Ctrl+Shift+Tab 轮换、Ctrl+1~9 定位。
// 外壳自身有焦点时走这里转给主进程；页面里的按键由主进程在 webContents 上直接处理。
const TAB_SHORTCUT_KEYS = new Set(['t', 'w', 'Tab', '1', '2', '3', '4', '5', '6', '7', '8', '9'])

document.addEventListener('keydown', (event) => {
  if (!event.ctrlKey || event.altKey || event.metaKey || !TAB_SHORTCUT_KEYS.has(event.key)) return
  event.preventDefault()
  window.browserShell.sendShortcut({ key: event.key, shift: event.shiftKey })
})

document.querySelectorAll('[data-window-action]').forEach((button) => {
  button.addEventListener('click', () => {
    window.browserShell[button.dataset.windowAction]()
  })
})

// 内容区矩形上报给主进程，主进程据此给 BrowserView setBounds；首个标签页也在收到矩形后才创建。
// ResizeObserver 在布局后触发，缩放 / 最大化都会覆盖到；用 rAF 合并同一帧内的多次通知。
let pendingBounds = null

function flushBounds() {
  if (!pendingBounds) return
  const { x, y, width, height } = pendingBounds
  pendingBounds = null
  window.browserShell.reportContentBounds({ x, y, width, height })
}

new ResizeObserver((entries) => {
  pendingBounds = entries[0].target.getBoundingClientRect()
  requestAnimationFrame(flushBounds)
}).observe(contentArea)

window.browserShell.onTabsChanged((next) => {
  // 快照里首次出现的 id 记为新开，播放展开动画
  for (const tab of next.tabs) {
    if (!tabElements.has(tab.id)) openingTabIds.add(tab.id)
  }
  const alive = new Set(next.tabs.map((tab) => tab.id))
  for (const id of closingTabIds) if (!alive.has(id)) closingTabIds.delete(id)
  snapshot = next
  render()
})
