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

export const UPLOAD_CATEGORY_DASH_EDU = 'DASH_EDU'

/** 大屏只读拉取宣教资源列表（上传在护理端「宣教资源」） */
export async function listUploadResources(
  category: string,
  wardCode?: string | null,
): Promise<UploadResourceVo[]> {
  const q = new URLSearchParams({ category })
  if (wardCode?.trim()) q.set('wardCode', wardCode.trim())
  return request<UploadResourceVo[]>(`/upload-resources?${q.toString()}`)
}
