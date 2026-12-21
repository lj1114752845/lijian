import { createBasePanelConfig, normalizeBasePanelConfig } from '../baseConfig'
import type { DashDataPanelConfig } from './types'

/** 表格：把存过行原样铺成列（无业务 parse 时的兜底） */
export const PARSE_TABLE_PASSTHROUGH = `{
  "columns": $count(rows) > 0
    ? $keys(rows[0]).{"key": $, "title": $, "flex": 1}
    : [{"key":"_","title":"—","flex":1}],
  "rows": rows
}`

/** 简单柱图：取首行数值列 */
export const PARSE_CHART_SAMPLE = `{
  "color": ["#18a8e8"],
  "tooltip": { "trigger": "axis" },
  "grid": { "left": 40, "right": 16, "top": 28, "bottom": 28 },
  "xAxis": {
    "type": "category",
    "data": $count(rows) > 0 ? rows.($string($lookup($, $keys($)[0]))) : ["—"]
  },
  "yAxis": { "type": "value", "minInterval": 1 },
  "series": [{
    "type": "bar",
    "barMaxWidth": 28,
    "data": $count(rows) > 0
      ? rows.($number($lookup($, $keys($)[1])) )
      : [0]
  }]
}`

export function createDefaultTableConfig(): DashDataPanelConfig {
  return {
    ...createBasePanelConfig({
      title: '数据表格',
      dataSource: '',
      dataArgs: '@WardCode',
    }),
    parse: PARSE_TABLE_PASSTHROUGH,
  }
}

export function createDefaultChartConfig(): DashDataPanelConfig {
  return {
    ...createBasePanelConfig({
      title: '图表',
      dataSource: '',
      dataArgs: '@WardCode',
    }),
    parse: PARSE_CHART_SAMPLE,
  }
}

function normalizeDataArgs(raw: string): string {
  return raw.replace(/\$\{([A-Za-z_][A-Za-z0-9_]*)\}/g, '@$1')
}

export function normalizeDataPanelConfig(
  raw: unknown,
  fallback: DashDataPanelConfig,
): DashDataPanelConfig {
  const src = (raw && typeof raw === 'object' ? raw : {}) as Partial<DashDataPanelConfig>
  const base = normalizeBasePanelConfig(src, fallback)
  const parse = typeof src.parse === 'string' && src.parse.trim() ? src.parse : fallback.parse
  const out: DashDataPanelConfig = {
    ...base,
    dataArgs: normalizeDataArgs(base.dataArgs),
    parse,
  }
  if (Array.isArray(src.toolbar) && src.toolbar.length) {
    out.toolbar = src.toolbar
  }
  if (src.style && typeof src.style === 'object') {
    out.style = src.style
  }
  return out
}
