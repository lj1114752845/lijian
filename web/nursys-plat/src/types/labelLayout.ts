/** 标签布局 schema（单位 mm；与屏幕床位卡 JSON 分离） */

export type LabelWidgetType = 'qrcode' | 'barcode' | 'text' | 'dataText'

export interface LabelWidgetStyle {
  fontSizeMm?: number
  fontWeight?: number
  color?: string
  textAlign?: 'left' | 'center' | 'right'
  /** 多行截断；0/不设 = 不截断 */
  lineClamp?: number
}

export interface LabelWidget {
  id: string
  type: LabelWidgetType
  /** mm */
  x: number
  y: number
  w: number
  h: number
  /** dataText / qrcode / barcode：绑定患者行字段 */
  bind?: string
  /** text：静态文案 */
  text?: string
  /** qrcode / barcode：底部明文，默认 true */
  showText?: boolean
  style?: LabelWidgetStyle
  /** 设计器显示名 */
  label?: string
}

export interface LabelLayout {
  version: 1
  name: string
  /** 纸宽 mm，院方可改 */
  widthMm: number
  /** 纸高 mm，院方可改 */
  heightMm: number
  widgets: LabelWidget[]
}

/** 开放行：属性 → 字符串（与床位卡行键对齐） */
export type LabelRow = Record<string, string>
