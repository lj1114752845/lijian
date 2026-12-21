/** 质控首页看板 JSON 契约（lmn_ui_layout.layout_type=QC_HOME） */

import {
  defaultRangeValue,
  mergeToolbarParams as mergeDataPanelToolbarParams,
  parseTableStyleConfig,
  type DataPanelConfig,
  type DataPanelTableStyle,
  type DataPanelToolbarControl,
  type DataPanelToolbarControlType,
  type DataPanelToolbarOption,
  type DataPanelToolbarOptionsFrom,
} from '@lijian/data-panel'
import {
  PARSE_ADVERSE_TREND,
  PARSE_CHECK_PASS_RATE,
  PARSE_KPI_BAR,
  PARSE_PIE_NAMED_COUNT,
  PARSE_QC_SUMMARY_TABLE,
  STYLE_QC_SUMMARY_TABLE,
} from '../components/home/qcHomeChartSamples'

/** 与 @lijian/data-panel 对齐的别名（质控首页） */
export type QcHomeTableStyleConfig = DataPanelTableStyle
export type QcHomeToolbarControlType = DataPanelToolbarControlType
export type QcHomeToolbarOption = DataPanelToolbarOption
export type QcHomeToolbarOptionsFrom = DataPanelToolbarOptionsFrom
export type QcHomeToolbarControl = DataPanelToolbarControl
export type QcHomePanelConfig = DataPanelConfig
export type QcHomeWidgetConfig = DataPanelConfig

/** 图表面板 / 表格面板：共用存过 + @Xxx 入参 + parse；产物形状由 type 决定 */
export type QcHomeWidgetType = 'chart' | 'table'

export interface QcHomeWidget {
  i: string
  x: number
  y: number
  w: number
  h: number
  type: QcHomeWidgetType
  title?: string
  config?: QcHomeWidgetConfig
}

export interface QcHomeLayout {
  version: 1
  widgets: QcHomeWidget[]
}

const WARD_SELECT: QcHomeToolbarControl = {
  key: 'wardCode',
  type: 'select',
  default: '',
  optionsFrom: {
    api: '/lookups/depts',
    parse: '[data[type="WARD"].{"label": name, "value": code}]',
    emptyLabel: '全部病区',
    emptyValue: '',
  },
}

/** 区间 + 病区（趋势 / 汇总） */
const PERIOD_WARD_TOOLBAR: QcHomeToolbarControl[] = [
  { key: 'period', type: 'dateRange', defaultDays: 7 },
  WARD_SELECT,
]

/** 仅病区（当日进度类） */
const WARD_TOOLBAR: QcHomeToolbarControl[] = [WARD_SELECT]

function panelCfg(
  dataSource: string,
  dataArgs: string,
  parse: string,
  toolbar?: QcHomeToolbarControl[],
  style?: QcHomeTableStyleConfig,
): QcHomePanelConfig {
  return {
    dataSource,
    dataArgs,
    parse,
    ...(toolbar?.length ? { toolbar } : {}),
    ...(style ? { style } : {}),
  }
}

/**
 * 内置默认：日常质控一屏（趋势 / 检查 / 高危 / KPI / 合格率 / 汇总表）。
 * 网格 12 列；工具条按面板需要挂 period+ward 或仅 ward。
 */
export const BUILTIN_QC_HOME_LAYOUT: QcHomeLayout = {
  version: 1,
  widgets: [
    {
      i: 'adverse-trend',
      x: 0,
      y: 0,
      w: 8,
      h: 7,
      type: 'chart',
      title: '不良事件趋势',
      config: panelCfg(
        'usp_qc_home_adverse_trend',
        '@periodStart,@periodEnd,@wardCode',
        PARSE_ADVERSE_TREND,
        PERIOD_WARD_TOOLBAR,
      ),
    },
    {
      i: 'check-progress',
      x: 8,
      y: 0,
      w: 4,
      h: 7,
      type: 'chart',
      title: '检查进度',
      config: panelCfg(
        'usp_qc_home_check_progress',
        '@wardCode',
        PARSE_PIE_NAMED_COUNT,
        WARD_TOOLBAR,
      ),
    },
    {
      i: 'risk-watch',
      x: 0,
      y: 7,
      w: 4,
      h: 6,
      type: 'chart',
      title: '在监高危',
      config: panelCfg(
        'usp_qc_home_risk_watch',
        '@wardCode',
        PARSE_PIE_NAMED_COUNT,
        WARD_TOOLBAR,
      ),
    },
    {
      i: 'kpi-alert',
      x: 4,
      y: 7,
      w: 4,
      h: 6,
      type: 'chart',
      title: 'KPI 超标',
      config: panelCfg(
        'usp_qc_home_kpi_alert',
        '@wardCode',
        PARSE_KPI_BAR,
        WARD_TOOLBAR,
      ),
    },
    {
      i: 'check-pass',
      x: 8,
      y: 7,
      w: 4,
      h: 6,
      type: 'chart',
      title: '检查合格率',
      config: panelCfg(
        'usp_qc_home_check_pass_rate',
        '@wardCode',
        PARSE_CHECK_PASS_RATE,
        WARD_TOOLBAR,
      ),
    },
    {
      i: 'qc-summary',
      x: 0,
      y: 13,
      w: 12,
      h: 7,
      type: 'table',
      title: '质控汇总',
      config: panelCfg(
        'usp_qc_home_summary',
        '@periodStart,@periodEnd,@wardCode',
        PARSE_QC_SUMMARY_TABLE,
        PERIOD_WARD_TOOLBAR,
        STYLE_QC_SUMMARY_TABLE,
      ),
    },
  ],
}

const WIDGET_TYPES = new Set<string>(['chart', 'table'])
const TOOLBAR_TYPES = new Set<string>(['segmented', 'select', 'dateRange'])

function parseOptions(raw: unknown): QcHomeToolbarOption[] {
  if (!Array.isArray(raw)) return []
  const options: QcHomeToolbarOption[] = []
  for (const o of raw) {
    if (!o || typeof o !== 'object') continue
    const opt = o as Record<string, unknown>
    const label = typeof opt.label === 'string' ? opt.label : ''
    const value = typeof opt.value === 'string' ? opt.value : ''
    if (!label) continue
    options.push({ label, value })
  }
  return options
}

function parseOptionsFrom(raw: unknown): QcHomeToolbarOptionsFrom | undefined {
  if (!raw || typeof raw !== 'object') return undefined
  const o = raw as Record<string, unknown>
  const api = typeof o.api === 'string' ? o.api.trim() : ''
  if (!api) return undefined
  const method = o.method === 'POST' ? 'POST' : o.method === 'GET' ? 'GET' : undefined
  const out: QcHomeToolbarOptionsFrom = { api }
  if (method) out.method = method
  if ('body' in o) out.body = o.body
  if (typeof o.parse === 'string') out.parse = o.parse
  if (typeof o.labelField === 'string') out.labelField = o.labelField
  if (typeof o.valueField === 'string') out.valueField = o.valueField
  if (typeof o.filterField === 'string') out.filterField = o.filterField
  if (o.filterValue != null) out.filterValue = String(o.filterValue)
  if (typeof o.emptyLabel === 'string') out.emptyLabel = o.emptyLabel
  if (typeof o.emptyValue === 'string') out.emptyValue = o.emptyValue
  return out
}

function parseToolbar(raw: unknown): QcHomeToolbarControl[] | undefined {
  if (!Array.isArray(raw) || raw.length === 0) return undefined
  const out: QcHomeToolbarControl[] = []
  for (const item of raw) {
    if (!item || typeof item !== 'object') continue
    const t = item as Record<string, unknown>
    const key = typeof t.key === 'string' ? t.key.trim() : ''
    const type = typeof t.type === 'string' ? t.type.trim() : ''
    if (!key || !TOOLBAR_TYPES.has(type)) continue

    if (type === 'dateRange') {
      const ctrl: QcHomeToolbarControl = { key, type: 'dateRange' }
      if (typeof t.default === 'string') ctrl.default = t.default
      const daysRaw = t.defaultDays
      const days =
        typeof daysRaw === 'number'
          ? daysRaw
          : typeof daysRaw === 'string'
            ? Number(daysRaw.trim())
            : NaN
      if (Number.isFinite(days) && days >= 1) {
        ctrl.defaultDays = Math.min(90, Math.floor(days))
      }
      out.push(ctrl)
      continue
    }

    const options = parseOptions(t.options)
    const optionsFrom = parseOptionsFrom(t.optionsFrom)
    if (!options.length && !optionsFrom) continue
    const ctrl: QcHomeToolbarControl = {
      key,
      type: type as 'segmented' | 'select',
      ...(options.length ? { options } : {}),
      ...(optionsFrom ? { optionsFrom } : {}),
    }
    if (typeof t.default === 'string') ctrl.default = t.default
    out.push(ctrl)
  }
  return out.length ? out : undefined
}

/**
 * 统一为当前契约：
 * - `${name}` → `@name`
 * - `@period,@ward…`（dateRange 打包占一参）→ `@periodStart,@periodEnd,@ward…`
 */
function normalizeDataArgs(raw: string): string {
  let s = raw.replace(/\$\{([A-Za-z_][A-Za-z0-9_]*)\}/g, '@$1')
  s = s.replace(
    /@period\s*[,，]\s*@wardCode/gi,
    '@periodStart,@periodEnd,@wardCode',
  )
  s = s.replace(/@period\s*[,，]\s*@ward/gi, '@periodStart,@periodEnd,@ward')
  return s
}

function parsePanelConfig(raw: unknown): QcHomePanelConfig | undefined {
  if (!raw || typeof raw !== 'object') return undefined
  const c = raw as Record<string, unknown>
  const dataSource = typeof c.dataSource === 'string' ? c.dataSource.trim() : ''
  const parse = typeof c.parse === 'string' ? c.parse : ''
  if (!dataSource || !parse.trim()) return undefined
  const dataArgs = normalizeDataArgs(typeof c.dataArgs === 'string' ? c.dataArgs : '')
  const toolbar = parseToolbar(c.toolbar)
  const style = parseTableStyleConfig(c.style)
  return {
    dataSource,
    dataArgs,
    parse,
    ...(toolbar ? { toolbar } : {}),
    ...(style ? { style } : {}),
  }
}

export function parseQcHomeLayout(json: string | null | undefined): QcHomeLayout | null {
  if (!json?.trim()) return null
  try {
    const raw = JSON.parse(json) as Partial<QcHomeLayout>
    if (!Array.isArray(raw.widgets)) return null
    const widgets: QcHomeWidget[] = []
    for (const w of raw.widgets) {
      if (!w || typeof w !== 'object') continue
      const type = String((w as QcHomeWidget).type || '')
      if (!WIDGET_TYPES.has(type)) continue
      const i = String((w as QcHomeWidget).i || '').trim()
      if (!i) continue
      const config = parsePanelConfig((w as QcHomeWidget).config)
      if (!config) continue
      widgets.push({
        i,
        x: Number((w as QcHomeWidget).x) || 0,
        y: Number((w as QcHomeWidget).y) || 0,
        w: Math.max(2, Number((w as QcHomeWidget).w) || 4),
        h: Math.max(3, Number((w as QcHomeWidget).h) || 4),
        type: type as QcHomeWidgetType,
        title: (w as QcHomeWidget).title?.trim() || undefined,
        config,
      })
    }
    if (widgets.length === 0 && raw.widgets.length > 0) return null
    return { version: 1, widgets }
  } catch {
    return null
  }
}

export { defaultRangeValue }

export function mergeToolbarParams(
  toolbar: QcHomeToolbarControl[],
  prev: Record<string, string> | undefined,
): Record<string, string> {
  return mergeDataPanelToolbarParams(toolbar, prev)
}

export function widgetTitle(w: QcHomeWidget): string {
  if (w.title?.trim()) return w.title.trim()
  return widgetTypeLabel(w.type)
}

export function widgetTypeLabel(type: QcHomeWidgetType): string {
  if (type === 'chart') return '图表'
  if (type === 'table') return '表格'
  return '部件'
}

export const QC_HOME_WIDGET_CATALOG: ReadonlyArray<{
  type: QcHomeWidgetType
  label: string
  w: number
  h: number
}> = [
  { type: 'chart', label: '图表', w: 6, h: 8 },
  { type: 'table', label: '表格', w: 6, h: 8 },
]

export function createQcHomeWidget(type: QcHomeWidgetType, existing: QcHomeWidget[]): QcHomeWidget {
  const meta = QC_HOME_WIDGET_CATALOG.find((c) => c.type === type) ?? QC_HOME_WIDGET_CATALOG[0]!
  const w = meta.w
  const h = meta.h
  let maxBottom = 0
  for (const it of existing) maxBottom = Math.max(maxBottom, it.y + it.h)
  const id = `${type}-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 6)}`
  if (type === 'table') {
    return {
      i: id,
      x: 0,
      y: maxBottom,
      w,
      h,
      type: 'table',
      title: '质控汇总',
      config: panelCfg(
        'usp_qc_home_summary',
        '@periodStart,@periodEnd,@wardCode',
        PARSE_QC_SUMMARY_TABLE,
        PERIOD_WARD_TOOLBAR,
        STYLE_QC_SUMMARY_TABLE,
      ),
    }
  }
  return {
    i: id,
    x: 0,
    y: maxBottom,
    w,
    h,
    type: 'chart',
    title: '不良事件趋势',
    config: panelCfg(
      'usp_qc_home_adverse_trend',
      '@periodStart,@periodEnd,@wardCode',
      PARSE_ADVERSE_TREND,
      PERIOD_WARD_TOOLBAR,
    ),
  }
}

export function cloneWidget(w: QcHomeWidget): QcHomeWidget {
  return {
    ...w,
    config: w.config
      ? {
          ...w.config,
          toolbar: w.config.toolbar?.map((c) => ({
            ...c,
            options: c.options?.map((o) => ({ ...o })),
            optionsFrom: c.optionsFrom ? { ...c.optionsFrom } : undefined,
          })),
          style: w.config.style
            ? (JSON.parse(JSON.stringify(w.config.style)) as QcHomeTableStyleConfig)
            : undefined,
        }
      : undefined,
  }
}

export function isPanelConfig(c: QcHomeWidgetConfig | undefined | null): c is QcHomePanelConfig {
  return !!c && typeof c.dataSource === 'string' && typeof c.parse === 'string'
}
