import type { SheetFormHost } from '@sheet/dom-gui'
import {
  UPLOAD_CATEGORY_QC_ADVERSE_FILE,
  UPLOAD_CATEGORY_QC_ADVERSE_PHOTO,
  UPLOAD_CATEGORY_QC_ADVERSE_VIDEO,
  deleteUploadResourceByUrl,
  getUploadResourceByUrl,
  uploadResource,
} from '../api/upload'

function categoryOf(controlType: string): string {
  if (controlType === 'Image') return UPLOAD_CATEGORY_QC_ADVERSE_PHOTO
  if (controlType === 'Video') return UPLOAD_CATEGORY_QC_ADVERSE_VIDEO
  return UPLOAD_CATEGORY_QC_ADVERSE_FILE
}

/** SheetForm 上传宿主（整改证据） */
export function createQcAdverseUploadHost(wardCode?: string | null): SheetFormHost {
  return {
    async uploadFile(args: {
      file: File
      itemCode: string
      controlType: 'Image' | 'Video' | 'File'
    }) {
      const vo = await uploadResource(categoryOf(args.controlType), args.file, wardCode)
      // 库表 fileName 为上传原名；勿用 URL 落盘名
      const name = (vo.fileName || args.file.name || '附件').trim() || '附件'
      return { url: vo.url, name }
    },
    async resolveUploadName(url: string) {
      try {
        const vo = await getUploadResourceByUrl(url)
        const name = (vo.fileName || '').trim()
        return name || null
      } catch {
        return null
      }
    },
    async deleteUpload(ref: { url: string; name?: string }) {
      if (!(ref.url || '').trim()) return
      await deleteUploadResourceByUrl(ref.url)
    },
  }
}
