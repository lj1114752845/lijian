import { request } from './http'

export const QC_HOME_LAYOUT_TYPE = 'QC_HOME'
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

export function fetchUiLayout(opts: {
  layoutType: string
  wardCode?: string | null
  exact?: boolean
  code?: string | null
}): Promise<UiLayoutDto | null> {
  const q = new URLSearchParams()
  q.set('layoutType', opts.layoutType)
  if (opts.wardCode) q.set('wardCode', opts.wardCode)
  if (opts.exact) q.set('exact', 'true')
  if (opts.code) q.set('code', opts.code)
  return request<UiLayoutDto | null>(`/bed-card-layouts?${q}`)
}

export function listUiLayouts(layoutType: string): Promise<UiLayoutDto[]> {
  const q = new URLSearchParams()
  q.set('layoutType', layoutType)
  return request<UiLayoutDto[]>(`/bed-card-layouts/list?${q}`)
}

export function saveUiLayout(body: {
  layoutType: string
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
  layoutType: string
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
  layoutType: string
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

export function fetchQcHomeLayout(code?: string | null): Promise<UiLayoutDto | null> {
  return fetchUiLayout({
    layoutType: QC_HOME_LAYOUT_TYPE,
    exact: !!code,
    code: code || undefined,
  })
}

export function listQcHomeLayouts(): Promise<UiLayoutDto[]> {
  return listUiLayouts(QC_HOME_LAYOUT_TYPE)
}

export function saveQcHomeLayout(body: {
  code?: string | null
  name?: string | null
  isDefault?: boolean | null
  layoutJson: string
}): Promise<UiLayoutDto> {
  return saveUiLayout({
    layoutType: QC_HOME_LAYOUT_TYPE,
    scope: 'GLOBAL',
    code: body.code,
    name: body.name,
    isDefault: body.isDefault,
    layoutJson: body.layoutJson,
  })
}

export function setDefaultQcHomeLayout(code: string): Promise<UiLayoutDto> {
  return setDefaultUiLayout({
    layoutType: QC_HOME_LAYOUT_TYPE,
    scope: 'GLOBAL',
    code,
  })
}
