export const LABEL_WIDGET_TYPE_OPTIONS: Array<{ value: string; label: string }> = [
  { value: 'qrcode', label: '二维码' },
  { value: 'barcode', label: '一维码' },
  { value: 'text', label: '文本' },
  { value: 'dataText', label: '数据文本' },
]

/** 绑定字段说明：与 usp_label_print_list 列别名一致，实施可在库中加列 */
export const LABEL_BIND_HINT =
  '填写存储过程列别名（如 cureNo、bedNo、name）；院方可改 usp_label_print_list 增字段'
