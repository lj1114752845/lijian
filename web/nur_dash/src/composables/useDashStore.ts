import { computed, nextTick, ref, watch } from 'vue'
import { findFreeSlot } from '../grid/place'
import {
  createEmptyPage,
  createPanelByType,
  createDefaultApp,
} from '../model/defaults'
import { loadApp, parseDashAppJson, saveApp } from '../model/storage'
import type { BasePanelConfig } from '../panels/baseConfig'
import { getPanelDef } from '../panels/definition'
import type {
  DashApp,
  DashCommon,
  DashMode,
  DashPage,
  DashPanel,
  DashPanelType,
  GridRect,
} from '../model/types'

function readModeFromUrl(): DashMode {
  const q = new URLSearchParams(window.location.search).get('mode')
  return q === 'edit' ? 'edit' : 'view'
}

function writeModeToUrl(mode: DashMode) {
  const url = new URL(window.location.href)
  if (mode === 'edit') url.searchParams.set('mode', 'edit')
  else url.searchParams.delete('mode')
  window.history.replaceState(null, '', url.toString())
}

const app = ref<DashApp>(loadApp())
const mode = ref<DashMode>(readModeFromUrl())
const selectedPanelId = ref<string | null>(null)
/** 展示套用已发布布局时不写草稿，避免冲掉配置模式未保存内容 */
let persistPaused = false
let persistTimer: ReturnType<typeof setTimeout> | null = null
let persistWarned = false

watch(
  app,
  (v) => {
    if (persistPaused) return
    if (persistTimer != null) clearTimeout(persistTimer)
    persistTimer = setTimeout(() => {
      persistTimer = null
      if (persistPaused) return
      const ok = saveApp(v)
      if (!ok && !persistWarned) {
        persistWarned = true
        console.warn('大屏布局保存失败：本地存储空间不足，请精简富文本/图片内容')
      } else if (ok) {
        persistWarned = false
      }
    }, 200)
  },
  { deep: true, flush: 'post' },
)

watch(mode, (m) => {
  writeModeToUrl(m)
  if (m === 'view') selectedPanelId.value = null
})

const activePage = computed<DashPage | null>(() => {
  const id = app.value.common.activePageId
  return app.value.pages.find((p) => p.id === id) ?? app.value.pages[0] ?? null
})

function ensureActivePage(): DashPage {
  const page = activePage.value
  if (page) return page
  const created = createEmptyPage()
  app.value.pages.push(created)
  app.value.common.activePageId = created.id
  return created
}

function setMode(next: DashMode) {
  if (mode.value === 'view' && next === 'edit') {
    // 以当前展示布局为编辑起点（勿回退本机旧草稿）
    selectedPanelId.value = null
    saveApp(app.value)
  }
  mode.value = next
}

function selectPanel(id: string | null) {
  if (mode.value !== 'edit') return
  selectedPanelId.value = id
}

function switchPage(pageId: string) {
  if (!app.value.pages.some((p) => p.id === pageId)) return
  app.value.common.activePageId = pageId
  selectedPanelId.value = null
}

function addPage() {
  const n = app.value.pages.length + 1
  const page = createEmptyPage(`页面 ${n}`)
  app.value.pages.push(page)
  app.value.common.activePageId = page.id
  selectedPanelId.value = null
}

function renamePage(pageId: string, name: string) {
  const page = app.value.pages.find((p) => p.id === pageId)
  if (!page) return
  const trimmed = name.trim()
  if (!trimmed) return
  page.name = trimmed
}

function removePage(pageId: string) {
  if (app.value.pages.length <= 1) return
  const idx = app.value.pages.findIndex((p) => p.id === pageId)
  if (idx < 0) return
  app.value.pages.splice(idx, 1)
  if (app.value.common.activePageId === pageId) {
    app.value.common.activePageId = app.value.pages[Math.max(0, idx - 1)].id
  }
  selectedPanelId.value = null
}

function addPanel(type: DashPanelType): boolean {
  const def = getPanelDef(type)
  if (!def) return false
  const page = ensureActivePage()
  const { cols, rows } = app.value.common
  const { w, h } = def.defaultSize
  const slot = findFreeSlot(page.panels, w, h, cols, rows)
  if (!slot) return false
  const panel = createPanelByType(type, { x: slot.x, y: slot.y })
  if (!panel) return false
  page.panels.push(panel)
  selectedPanelId.value = panel.id
  return true
}

function removePanel(panelId: string) {
  const page = activePage.value
  if (!page) return
  const idx = page.panels.findIndex((p) => p.id === panelId)
  if (idx < 0) return
  page.panels.splice(idx, 1)
  if (selectedPanelId.value === panelId) selectedPanelId.value = null
}

function updatePanelRect(panelId: string, rect: GridRect): boolean {
  const page = activePage.value
  if (!page) return false
  const panel = page.panels.find((p) => p.id === panelId)
  if (!panel) return false
  panel.x = rect.x
  panel.y = rect.y
  panel.w = rect.w
  panel.h = rect.h
  return true
}

function updatePanelConfig(panelId: string, patch: Partial<BasePanelConfig> & Record<string, unknown>) {
  const page = activePage.value
  if (!page) return
  const panel = page.panels.find((p) => p.id === panelId)
  if (!panel) return
  Object.assign(panel.config, patch)
}

function setPanelConfig(panelId: string, config: BasePanelConfig) {
  const page = activePage.value
  if (!page) return
  const panel = page.panels.find((p) => p.id === panelId)
  if (!panel) return
  panel.config = config
}

function updateCommon(patch: Partial<DashCommon>) {
  if (patch.margin) {
    const mx = Math.max(0, Math.min(24, Math.round(patch.margin[0])))
    const my = Math.max(0, Math.min(24, Math.round(patch.margin[1])))
    patch = { ...patch, margin: [mx, my] }
  }
  Object.assign(app.value.common, patch)
}

function clearCurrentPage() {
  const page = activePage.value
  if (!page) return
  page.panels = []
  selectedPanelId.value = null
}

function resetApp() {
  app.value = createDefaultApp()
  selectedPanelId.value = null
  mode.value = 'edit'
}

/** 套用已发布布局到当前白板（不写本机草稿）。解析失败返回 false。 */
function applyPublishedApp(json: string): boolean {
  const parsed = parseDashAppJson(json)
  if (!parsed) return false
  if (persistTimer != null) {
    clearTimeout(persistTimer)
    persistTimer = null
  }
  persistPaused = true
  app.value = parsed
  selectedPanelId.value = null
  // post 冲刷的 watcher 先于 nextTick 回调执行，复位放其后才能真正跳过本次持久化
  nextTick(() => {
    persistPaused = false
  })
  return true
}

function selectedPanel(): DashPanel | null {
  const page = activePage.value
  if (!page || !selectedPanelId.value) return null
  return page.panels.find((p) => p.id === selectedPanelId.value) ?? null
}

export function useDashStore() {
  return {
    app,
    mode,
    selectedPanelId,
    activePage,
    setMode,
    selectPanel,
    switchPage,
    addPage,
    renamePage,
    removePage,
    addPanel,
    removePanel,
    updatePanelRect,
    updatePanelConfig,
    setPanelConfig,
    updateCommon,
    clearCurrentPage,
    resetApp,
    applyPublishedApp,
    selectedPanel,
  }
}
