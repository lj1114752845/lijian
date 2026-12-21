import { ensurePanelCatalog } from '../panels/catalog'
import { getPanelDef } from '../panels/definition'
import { clampRect } from '../grid/math'
import { normalizeSkinId } from '../skins'
import { createDefaultApp } from './defaults'
import {
  GRID_COLS,
  GRID_ROWS,
  MIN_PANEL_H,
  MIN_PANEL_W,
  type DashApp,
  type DashFooterStyle,
  type DashHeaderStyle,
  type DashHeaderTextStyle,
  type DashPanel,
} from './types'

ensurePanelCatalog()

const STORAGE_KEY = 'nur_dash.app.v1'

function clampFont(n: unknown, fallback: number): number {
  const v = typeof n === 'number' ? n : Number(n)
  if (!Number.isFinite(v)) return fallback
  return Math.max(12, Math.min(36, Math.round(v)))
}

function normalizeTextStyle(
  raw: Partial<DashHeaderTextStyle> | undefined,
  fallback: DashHeaderTextStyle,
): DashHeaderTextStyle {
  return {
    fontSize: clampFont(raw?.fontSize, fallback.fontSize),
    color: typeof raw?.color === 'string' ? raw.color : fallback.color,
  }
}

function normalizeHeader(raw: unknown): DashHeaderStyle {
  const def = createDefaultApp().common.header
  const h = (raw ?? {}) as Partial<DashHeaderStyle>
  return {
    visible: h.visible !== false,
    showHospital: h.showHospital !== false,
    showClock: h.showClock !== false,
    showWard: h.showWard !== false,
    hospital: normalizeTextStyle(h.hospital, def.hospital),
    clock: normalizeTextStyle(h.clock, def.clock),
    ward: normalizeTextStyle(h.ward, def.ward),
    showLogout: h.showLogout !== false,
  }
}

function normalizeFooter(raw: unknown): DashFooterStyle {
  const def = createDefaultApp().common.footer
  const f = (raw ?? {}) as Partial<DashFooterStyle>
  const speed = typeof f.marqueeSpeedSec === 'number' ? f.marqueeSpeedSec : def.marqueeSpeedSec
  return {
    visible: f.visible !== false,
    marqueeText: typeof f.marqueeText === 'string' ? f.marqueeText : def.marqueeText,
    marqueeFontSize: clampFont(f.marqueeFontSize, def.marqueeFontSize),
    marqueeColor: typeof f.marqueeColor === 'string' ? f.marqueeColor : def.marqueeColor,
    marqueeSpeedSec: Math.max(8, Math.min(120, Math.round(speed) || def.marqueeSpeedSec)),
    showMarquee: f.showMarquee !== false,
    showPageSwitch: f.showPageSwitch !== false,
  }
}

function finiteOr(v: unknown, fallback: number): number {
  const n = Number(v)
  return Number.isFinite(n) ? n : fallback
}

function normalizePanel(raw: DashPanel, cols: number, rows: number): DashPanel | null {
  if (!raw || typeof raw !== 'object') return null
  // 废弃类型直接丢弃
  if (raw.type === 'empty' || raw.type === 'dataList') return null

  const def = getPanelDef(raw.type)
  if (!def) return null
  const rect = clampRect(
    {
      x: finiteOr(raw.x, 0),
      y: finiteOr(raw.y, 0),
      w: Math.max(MIN_PANEL_W, finiteOr(raw.w, def.defaultSize.w)),
      h: Math.max(MIN_PANEL_H, finiteOr(raw.h, def.defaultSize.h)),
    },
    cols,
    rows,
    MIN_PANEL_W,
    MIN_PANEL_H,
  )
  return {
    id: String(raw.id || ''),
    type: def.type,
    x: rect.x,
    y: rect.y,
    w: rect.w,
    h: rect.h,
    config: def.normalizeConfig(raw.config),
  }
}

/** 解析整份白板 JSON；形状不对返回 null（调用方用内置默认）。 */
export function parseDashAppJson(raw: string | null | undefined): DashApp | null {
  if (!raw?.trim()) return null
  try {
    const parsed = JSON.parse(raw) as DashApp
    if (parsed?.version !== 1 || !Array.isArray(parsed.pages) || !parsed.common) {
      return null
    }
    if (!parsed.pages.length) return null
    if (!parsed.pages.some((p) => p.id === parsed.common.activePageId)) {
      parsed.common.activePageId = parsed.pages[0]!.id
    }
    const m = parsed.common.margin
    if (!Array.isArray(m) || m.length !== 2) {
      parsed.common.margin = [0, 0]
    } else {
      parsed.common.margin = [
        Math.max(0, Math.min(24, Number(m[0]) || 0)),
        Math.max(0, Math.min(24, Number(m[1]) || 0)),
      ]
    }
    parsed.common.theme = normalizeSkinId(parsed.common.theme)
    parsed.common.header = normalizeHeader(parsed.common.header)
    parsed.common.footer = normalizeFooter(parsed.common.footer)
    const defCommon = createDefaultApp().common
    const scrollSec = Number(parsed.common.autoScrollIntervalSec)
    parsed.common.autoScrollIntervalSec = Number.isFinite(scrollSec)
      ? Math.max(0, Math.min(3600, Math.round(scrollSec)))
      : defCommon.autoScrollIntervalSec
    const refreshSec = Number(parsed.common.autoRefreshIntervalSec)
    parsed.common.autoRefreshIntervalSec = Number.isFinite(refreshSec)
      ? Math.max(0, Math.min(3600, Math.round(refreshSec)))
      : defCommon.autoRefreshIntervalSec
    // 网格行列须为有限正整数，否则 measureCells 除零 → 面板定位 NaN/Infinity
    const cols = Math.round(Number(parsed.common.cols))
    const rows = Math.round(Number(parsed.common.rows))
    parsed.common.cols = Number.isFinite(cols) && cols > 0 ? cols : GRID_COLS
    parsed.common.rows = Number.isFinite(rows) && rows > 0 ? rows : GRID_ROWS
    parsed.pages = parsed.pages.map((page) => {
      // id 去重仅限页内：跨页允许复用同一 id（如复制页），不静默丢弃
      const seenPanelIds = new Set<string>()
      return {
        ...page,
        panels: (page.panels ?? [])
          .map((p) => normalizePanel(p, parsed.common.cols, parsed.common.rows))
          .filter((p): p is DashPanel => {
            if (!p || !p.id || seenPanelIds.has(p.id)) return false
            seenPanelIds.add(p.id)
            return true
          }),
      }
    })
    return parsed
  } catch {
    return null
  }
}

export function loadApp(): DashApp {
  try {
    return parseDashAppJson(localStorage.getItem(STORAGE_KEY)) ?? createDefaultApp()
  } catch {
    return createDefaultApp()
  }
}

/** 持久化布局；localStorage 配额不足等异常时返回 false，不向防抖回调抛出。 */
export function saveApp(app: DashApp): boolean {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(app))
    return true
  } catch {
    return false
  }
}
