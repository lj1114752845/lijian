/** 床位卡布局 schema（信息层 v1） */

export type BedCardWidgetType =
  | 'bedNo'
  | 'name'
  | 'ageGender'
  | 'careLevel'
  | 'cureNo'
  | 'diagnosis'
  | 'admitDate'
  | 'skinTest'
  | 'riskTags'
  | 'customText'

/** 声明式样式规则：条件字段均为行上的字符串 */
export interface BedCardStyleRule {
  when: {
    field: string
    eq?: string
    neq?: string
    nonempty?: boolean
  }
  set: Partial<BedCardWidgetStyle>
}

export interface BedCardWidgetStyle {
  fontSize?: number
  fontWeight?: number
  color?: string
  background?: string
  borderRadius?: number
  textAlign?: 'left' | 'center' | 'right'
  paddingX?: number
  paddingY?: number
  lineHeight?: number
  /** 多行截断；0/不设 = 不截断 */
  lineClamp?: number
  rules?: BedCardStyleRule[]
}

export interface BedCardWidget {
  id: string
  type: BedCardWidgetType
  x: number
  y: number
  w: number
  /** 不设则按内容/字号自适应高度 */
  h?: number
  /** 主绑定属性名（开放行 key） */
  bind?: string
  /** 多字段组件额外绑定，如 ageGender: { age, gender } */
  binds?: Record<string, string>
  style?: BedCardWidgetStyle
  /** riskTags：分隔符，默认逗号 */
  separator?: string
  /** 设计器显示名 */
  label?: string
}

export interface BedCardLayout {
  version: 1
  name: string
  width: number
  height: number
  borderRadius: number
  /** 卡片容器样式（含按性别换底色等规则） */
  cardStyle: BedCardWidgetStyle
  widgets: BedCardWidget[]
  /**
   * 悬浮菜单功能键（顺序即展示顺序），取值见 bedActions.key（临床现有模块）。
   * 只配「有哪些 / 顺序」，不开放像素级布局。
   */
  hoverActions: string[]
}

/** 开放行：属性 → 字符串 */
export type BedCardRow = Record<string, string>
