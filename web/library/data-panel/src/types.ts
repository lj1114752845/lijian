/** 面板种类：同一项目内图表 + 表格 */
export type DataPanelKind = 'chart' | 'table'

export type DataPanelToolbarControlType = 'segmented' | 'select' | 'dateRange'

export interface DataPanelToolbarOption {
  label: string
  value: string
}

export interface DataPanelToolbarOptionsFrom {
  /** 相对 /api 路径，如 `/lookups/depts`；经 Host.requestApi 请求 */
  api: string
  method?: 'GET' | 'POST'
  body?: unknown
  /** 输入 `{ data: 接口体 }` → `[{label,value}]` */
  parse?: string
  labelField?: string
  valueField?: string
  filterField?: string
  filterValue?: string
  emptyLabel?: string
  emptyValue?: string
}

export interface DataPanelToolbarControl {
  key: string
  type: DataPanelToolbarControlType
  options?: DataPanelToolbarOption[]
  optionsFrom?: DataPanelToolbarOptionsFrom
  /** 显式默认打包值 `YYYY-MM-DD,YYYY-MM-DD`；有则优先于 defaultDays */
  default?: string
  /**
   * dateRange：默认近 N 天（含今天），1–90，默认 7。
   * 也接受 JSON 数字字符串（如 `"14"`）。
   */
  defaultDays?: number | string
}

export interface DataPanelTableBoxStyle {
  background?: string
  color?: string
  fontSize?: number
  fontWeight?: number | string
  align?: 'left' | 'center' | 'right'
}

export interface DataPanelTableRowRule {
  when: string
  style: DataPanelTableBoxStyle
}

export interface DataPanelTableCellRule {
  column: string
  when: string
  style: DataPanelTableBoxStyle
}

/** 表头独立；正文叠层：单元格 > 行 > 列 */
export interface DataPanelTableStyle {
  header?: DataPanelTableBoxStyle
  columns?: Record<string, DataPanelTableBoxStyle>
  rowRules?: DataPanelTableRowRule[]
  cellRules?: DataPanelTableCellRule[]
}

/**
 * 图表 / 表格共用配置。
 * - dataArgs：逗号分隔；`@Name` 从外部 vars / toolbar 取值（大小写不敏感）
 * - chart：parse → ECharts option
 * - table：parse → { columns, rows }
 */
export interface DataPanelConfig {
  dataSource: string
  dataArgs: string
  parse: string
  toolbar?: DataPanelToolbarControl[]
  style?: DataPanelTableStyle
}
