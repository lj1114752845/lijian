/** 与护理端 bedCardLayout 对齐的单卡布局 schema（大屏存面板配置） */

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
  lineClamp?: number
  rules?: BedCardStyleRule[]
}

export interface BedCardWidget {
  id: string
  type: BedCardWidgetType
  x: number
  y: number
  w: number
  h?: number
  bind?: string
  binds?: Record<string, string>
  style?: BedCardWidgetStyle
  separator?: string
  label?: string
}

export interface BedCardLayout {
  version: 1
  name: string
  width: number
  height: number
  borderRadius: number
  cardStyle: BedCardWidgetStyle
  widgets: BedCardWidget[]
}

export type BedCardRow = Record<string, string>
