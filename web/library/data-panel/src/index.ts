/** @lijian/data-panel — 通用图表/表格数据面板（一库两种面板） */

export type {
  DataPanelKind,
  DataPanelToolbarControlType,
  DataPanelToolbarOption,
  DataPanelToolbarOptionsFrom,
  DataPanelToolbarControl,
  DataPanelTableBoxStyle,
  DataPanelTableRowRule,
  DataPanelTableCellRule,
  DataPanelTableStyle,
  DataPanelConfig,
} from './types'

export type { DataPanelHost } from './host'
export { DATA_PANEL_HOST_KEY, DATA_PANEL_EDITING_KEY } from './host'

export {
  splitDataArgs,
  expandArgValue,
  resolveDataArgs,
  mergePanelVars,
} from './resolveArgs'

export {
  evalChartParse,
  evalTableParse,
  flexWidths,
  type DataPanelTableColumn,
  type DataPanelTableModel,
} from './evalParse'

export {
  evalStyleWhen,
  parseBoxStyle,
  parseTableStyleConfig,
  mergeBoxStyles,
  boxStyleToCss,
  resolveRowStyle,
  resolveCellStyle,
} from './tableStyle'

export {
  formatYmd,
  defaultRangeValue,
  normalizeDefaultDays,
  parseRangeValue,
  packRangeValue,
  applyDateRangeParams,
  rangeDayCount,
} from './toolbarDateRange'

export { loadToolbarOptions } from './toolbarOptions'
export { defaultToolbarParams, mergeToolbarParams } from './toolbarDefaults'

export { default as ChartPanel } from './ChartPanel.vue'
export { default as TablePanel } from './TablePanel.vue'
export { default as PanelToolbar } from './PanelToolbar.vue'
export { default as ChartHost } from './ChartHost.vue'
