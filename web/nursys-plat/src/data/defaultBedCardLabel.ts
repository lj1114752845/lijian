import type { LabelLayout, LabelRow } from '../types/labelLayout'

/** 默认床位卡标签：50×50mm 方正；自上而下：二维码 → 床号（均绑 bedNo）。 */
export const defaultBedCardLabelLayout: LabelLayout = {
  version: 1,
  name: '默认床位卡',
  widthMm: 50,
  heightMm: 50,
  widgets: [
    {
      id: 'w-qr',
      type: 'qrcode',
      label: '床号二维码',
      x: 10,
      y: 4,
      w: 30,
      h: 30,
      bind: 'bedNo',
      showText: false,
    },
    {
      id: 'w-bed',
      type: 'dataText',
      label: '床号',
      x: 2,
      y: 36,
      w: 46,
      h: 10,
      bind: 'bedNo',
      style: { fontSizeMm: 7, fontWeight: 800, textAlign: 'center' },
    },
  ],
}

export const defaultBedCardPreviewRow: LabelRow = {
  bedNo: '加10',
}
