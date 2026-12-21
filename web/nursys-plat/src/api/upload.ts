import { request } from './http'

export interface UploadResourceVo {
  id: string
  category: string
  fileName: string
  contentType: string
  sizeBytes: number
  url: string
  wardCode: string | null
  createTime: string | null
}

export const UPLOAD_CATEGORY_USER_AVATAR = 'USER_AVATAR'
export const UPLOAD_CATEGORY_DASH_EDU = 'DASH_EDU'
export const UPLOAD_CATEGORY_QC_ADVERSE_PHOTO = 'QC_ADVERSE_PHOTO'
export const UPLOAD_CATEGORY_QC_ADVERSE_VIDEO = 'QC_ADVERSE_VIDEO'
export const UPLOAD_CATEGORY_QC_ADVERSE_FILE = 'QC_ADVERSE_FILE'
export const UPLOAD_CATEGORY_APP_APK = 'APP_APK'

export async function listUploadResources(
  category: string,
  wardCode?: string | null,
): Promise<UploadResourceVo[]> {
  const q = new URLSearchParams({ category })
  if (wardCode?.trim()) q.set('wardCode', wardCode.trim())
  return request<UploadResourceVo[]>(`/upload-resources?${q.toString()}`)
}

export async function uploadResource(
  category: string,
  file: File,
  wardCode?: string | null,
): Promise<UploadResourceVo> {
  const form = new FormData()
  const name = file.name.trim() || 'file'
  form.append('file', file, name)
  const q = new URLSearchParams({ category })
  if (wardCode?.trim()) q.set('wardCode', wardCode.trim())
  if (name) q.set('fileName', name)
  return request<UploadResourceVo>(`/upload-resources?${q.toString()}`, {
    method: 'POST',
    body: form,
  })
}

/** 按 URL 取资源（fileName 为上传时原名） */
export async function getUploadResourceByUrl(url: string): Promise<UploadResourceVo> {
  const q = new URLSearchParams({ url: url.trim() })
  return request<UploadResourceVo>(`/upload-resources/by-url?${q.toString()}`)
}

export async function deleteUploadResource(id: string): Promise<void> {
  await request<unknown>(`/upload-resources/${encodeURIComponent(id)}`, {
    method: 'DELETE',
  })
}

export async function deleteUploadResourceByUrl(url: string): Promise<void> {
  const q = new URLSearchParams({ url })
  await request<unknown>(`/upload-resources/by-url?${q.toString()}`, {
    method: 'DELETE',
  })
}
