import { request } from './http'

export interface AppRelease {
  id: number
  appId: string
  platform: string
  versionName: string
  versionCode: number
  forceUpdate: boolean
  apkUrl: string
  changelog: string | null
  published: boolean
  publishedAt: string | null
  createTime: string | null
  createName: string | null
  updateTime: string | null
}

export const APP_RELEASE_OPTIONS = [
  { label: '移动质控（mob_nur_qc）', value: 'mob_nur_qc' },
  { label: '移动护理（mobile_nursing）', value: 'mobile_nursing' },
] as const

export function listAppReleases(): Promise<AppRelease[]> {
  return request<AppRelease[]>('/app-releases')
}

export function createAppRelease(body: {
  appId: string
  platform?: string
  versionName: string
  versionCode: number
  forceUpdate?: boolean
  apkUrl: string
  changelog?: string | null
  publish?: boolean
}): Promise<number> {
  return request<number>('/app-releases', {
    method: 'POST',
    body: JSON.stringify(body),
  })
}

export function updateAppRelease(
  id: number,
  body: {
    appId: string
    platform?: string
    versionName: string
    versionCode: number
    forceUpdate?: boolean
    apkUrl: string
    changelog?: string | null
    publish?: boolean
  },
): Promise<null> {
  return request<null>(`/app-releases/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  })
}

export function publishAppRelease(id: number, published = true): Promise<null> {
  const q = published ? 'true' : 'false'
  return request<null>(`/app-releases/${id}/publish?published=${q}`, { method: 'POST' })
}

export function deleteAppRelease(id: number): Promise<null> {
  return request<null>(`/app-releases/${id}`, { method: 'DELETE' })
}
