import { request } from './http'
import type { BedCardLayout } from '../types/bedCardLayout'
import type { LabelLayout } from '../types/labelLayout'

export type UiLayoutType =
  | 'BED_CARD'
  | 'TEMP_CHART'
  | 'LABEL_WRIST'
  | 'LABEL_BED_CARD'
  | 'PRINT_HEADER_PORTRAIT'
  | 'PRINT_HEADER_LANDSCAPE'
  | 'QC_HOME'

/** 单套类布局默认 code */
export const UI_LAYOUT_CODE_DEFAULT = 'DEFAULT'

export interface UiLayoutDto {
  id?: string | null
  layoutType?: string | null
  code?: string | null
  scope: string
  wardCode?: string | null
  name?: string | null
  isDefault?: boolean | null
  layoutJson: string
  version?: number
}

export function fetchUiLayout(
  layoutType: UiLayoutType,
  wardCode?: string | null,
  opts?: { exact?: boolean; code?: string | null },
): Promise<UiLayoutDto | null> {
  const q = new URLSearchParams()
  q.set('layoutType', layoutType)
  if (wardCode) q.set('wardCode', wardCode)
  if (opts?.exact) q.set('exact', 'true')
  if (opts?.code) q.set('code', opts.code)
  return request<UiLayoutDto | null>(`/lookups/ui-layouts?${q}`)
}

/** 某类型下全部配置（含 GLOBAL 默认 + 各病区 + 多 code） */
export function listUiLayouts(layoutType: UiLayoutType): Promise<UiLayoutDto[]> {
  const q = new URLSearchParams()
  q.set('layoutType', layoutType)
  return request<UiLayoutDto[]>(`/bed-card-layouts/list?${q}`)
}

export function saveUiLayout(body: {
  layoutType: UiLayoutType
  scope: string
  wardCode?: string | null
  code?: string | null
  name?: string | null
  isDefault?: boolean | null
  layoutJson: string
}): Promise<UiLayoutDto> {
  return request('/bed-card-layouts', {
    method: 'PUT',
    body: JSON.stringify({
      ...body,
      code: body.code?.trim() || UI_LAYOUT_CODE_DEFAULT,
    }),
  })
}

export function setDefaultUiLayout(body: {
  layoutType: UiLayoutType
  scope: string
  wardCode?: string | null
  code: string
}): Promise<UiLayoutDto> {
  return request('/bed-card-layouts/default', {
    method: 'POST',
    body: JSON.stringify({
      layoutType: body.layoutType,
      scope: body.scope,
      wardCode: body.wardCode ?? '',
      code: body.code,
    }),
  })
}

export function deleteUiLayout(body: {
  layoutType: UiLayoutType
  scope: string
  wardCode?: string | null
  code?: string | null
}): Promise<null> {
  const q = new URLSearchParams()
  q.set('layoutType', body.layoutType)
  q.set('scope', body.scope)
  q.set('code', body.code?.trim() || UI_LAYOUT_CODE_DEFAULT)
  if (body.wardCode) q.set('wardCode', body.wardCode)
  return request(`/bed-card-layouts?${q}`, { method: 'DELETE' })
}

export function fetchBedCardLayout(
  wardCode?: string | null,
  opts?: { exact?: boolean; code?: string | null },
): Promise<UiLayoutDto | null> {
  return fetchUiLayout('BED_CARD', wardCode, opts)
}

export function saveBedCardLayout(body: {
  scope: string
  wardCode?: string | null
  code?: string | null
  name?: string | null
  isDefault?: boolean | null
  layoutJson: string
}): Promise<UiLayoutDto> {
  return saveUiLayout({ ...body, layoutType: 'BED_CARD' })
}

export function deleteBedCardLayout(body: {
  scope: string
  wardCode?: string | null
  code?: string | null
}): Promise<null> {
  return deleteUiLayout({ ...body, layoutType: 'BED_CARD' })
}

export function listBedCardLayouts(): Promise<UiLayoutDto[]> {
  return listUiLayouts('BED_CARD')
}

export function parseLayoutJson(json: string): BedCardLayout | null {
  try {
    return JSON.parse(json) as BedCardLayout
  } catch {
    return null
  }
}

export function parseLabelLayoutJson(json: string): LabelLayout | null {
  try {
    return JSON.parse(json) as LabelLayout
  } catch {
    return null
  }
}
