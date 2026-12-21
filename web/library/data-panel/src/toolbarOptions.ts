import { compileJsonata } from './evalParse'
import type { DataPanelHost } from './host'
import type { DataPanelToolbarOption, DataPanelToolbarOptionsFrom } from './types'

const API_PATH = /^\/[A-Za-z0-9._~/-]+(\?[A-Za-z0-9._~&=%+,!-]*)?$/

function fieldOf(row: Record<string, unknown>, name: string): string {
  const v = row[name]
  if (v == null) return ''
  return String(v).trim()
}

function normalizeOptions(raw: unknown): DataPanelToolbarOption[] {
  if (!Array.isArray(raw)) {
    throw new Error('选项产物须为数组 [{label,value}]')
  }
  const out: DataPanelToolbarOption[] = []
  for (const item of raw) {
    if (!item || typeof item !== 'object') continue
    const row = item as Record<string, unknown>
    const label = fieldOf(row, 'label') || fieldOf(row, 'name')
    const value =
      row.value != null
        ? String(row.value).trim()
        : row.code != null
          ? String(row.code).trim()
          : ''
    if (!label) continue
    out.push({ label, value })
  }
  return out
}

function mapByFields(raw: unknown, from: DataPanelToolbarOptionsFrom): DataPanelToolbarOption[] {
  if (!Array.isArray(raw)) {
    throw new Error('无 parse 时选项接口须返回数组；或配置 parse 转换')
  }
  const labelField = from.labelField?.trim() || 'name'
  const valueField = from.valueField?.trim() || 'code'
  const filterField = from.filterField?.trim()
  const filterValue = from.filterValue
  const out: DataPanelToolbarOption[] = []
  for (const item of raw) {
    if (!item || typeof item !== 'object') continue
    const row = item as Record<string, unknown>
    if (filterField) {
      const fv = fieldOf(row, filterField)
      if (filterValue != null && fv !== String(filterValue)) continue
    }
    const label = fieldOf(row, labelField)
    const value = fieldOf(row, valueField)
    if (!label) continue
    out.push({ label, value })
  }
  return out
}

async function mapByParse(raw: unknown, expression: string): Promise<DataPanelToolbarOption[]> {
  const mapped = await compileJsonata(expression.trim()).evaluate({ data: raw })
  return normalizeOptions(mapped)
}

/** 经 Host.requestApi 拉选项 */
export async function loadToolbarOptions(
  host: DataPanelHost,
  from: DataPanelToolbarOptionsFrom,
): Promise<DataPanelToolbarOption[]> {
  if (!host.requestApi) {
    throw new Error('Host 未实现 requestApi，无法加载 optionsFrom')
  }
  const api = from.api.trim()
  if (!API_PATH.test(api) || api.includes('..')) {
    throw new Error('optionsFrom.api 须为相对路径，如 /lookups/depts')
  }
  const method = (from.method || 'GET').toUpperCase()
  const init: RequestInit =
    method === 'POST'
      ? { method: 'POST', body: JSON.stringify(from.body ?? {}) }
      : { method: 'GET' }
  const raw = await host.requestApi<unknown>(api, init)

  let out: DataPanelToolbarOption[]
  const expr = from.parse?.trim()
  if (expr) {
    out = await mapByParse(raw, expr)
  } else {
    out = mapByFields(raw, from)
  }

  if (from.emptyLabel != null) {
    out = [{ label: from.emptyLabel, value: from.emptyValue ?? '' }, ...out]
  }
  return out
}
