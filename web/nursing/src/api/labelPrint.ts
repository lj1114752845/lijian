import { request } from './http'

/** 标签打印病人开放行：键 = usp_label_print_list 列别名 */
export type LabelPrintPatientRow = Record<string, string>

export function listLabelPrintPatients(wardCode?: string | null): Promise<LabelPrintPatientRow[]> {
  const q = new URLSearchParams()
  if (wardCode) q.set('wardCode', wardCode)
  const suffix = q.toString() ? `?${q}` : ''
  return request<LabelPrintPatientRow[]>(`/labels/print-patients${suffix}`)
}
