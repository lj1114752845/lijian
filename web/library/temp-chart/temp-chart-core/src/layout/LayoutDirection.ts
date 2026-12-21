export const LayoutDirection = {
  Vertical: 'vertical',
  Horizontal: 'horizontal',
} as const

export type LayoutDirection = (typeof LayoutDirection)[keyof typeof LayoutDirection]

export const CrossAlign = {
  Start: 'start',
  Center: 'center',
  End: 'end',
  Stretch: 'stretch',
} as const

export type CrossAlign = (typeof CrossAlign)[keyof typeof CrossAlign]

export const MainAlign = {
  Start: 'start',
  Center: 'center',
  End: 'end',
  SpaceBetween: 'space-between',
} as const

export type MainAlign = (typeof MainAlign)[keyof typeof MainAlign]
