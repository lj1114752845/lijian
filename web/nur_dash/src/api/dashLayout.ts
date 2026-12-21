import { request } from './http'

export const DASH_LAYOUT_TYPE = 'DASH_APP'
export const UI_LAYOUT_CODE_DEFAULT = 'DEFAULT'

export interface DashLayoutDto {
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

export function fetchDashLayout(
  wardCode?: string | null,
  opts?: { exact?: boolean; code?: string | null },
): Promise<DashLayoutDto | null> {
  const q = new URLSearchParams()
  q.set('layoutType', DASH_LAYOUT_TYPE)
  if (wardCode) q.set('wardCode', wardCode)
  if (opts?.exact) q.set('exact', 'true')
  if (opts?.code) q.set('code', opts.code)
  return request<DashLayoutDto | null>(`/bed-card-layouts?${q}`)
}

export function listDashLayouts(): Promise<DashLayoutDto[]> {
  const q = new URLSearchParams()
  q.set('layoutType', DASH_LAYOUT_TYPE)
  return request<DashLayoutDto[]>(`/bed-card-layouts/list?${q}`)
}

export function saveDashLayout(body: {
  scope: 'GLOBAL' | 'WARD'
  wardCode?: string | null
  code?: string | null
  name?: string | null
  isDefault?: boolean | null
  layoutJson: string
}): Promise<DashLayoutDto> {
  return request<DashLayoutDto>('/bed-card-layouts', {
    method: 'PUT',
    body: JSON.stringify({
      layoutType: DASH_LAYOUT_TYPE,
      scope: body.scope,
      wardCode: body.wardCode ?? '',
      code: body.code?.trim() || UI_LAYOUT_CODE_DEFAULT,
      name: body.name ?? null,
      isDefault: body.isDefault ?? true,
      layoutJson: body.layoutJson,
    }),
  })
}
