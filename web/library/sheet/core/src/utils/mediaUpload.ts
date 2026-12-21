import type { ControlType, ItemExtPropertiesData } from '../types/config'
import { isFlagOn, toFlag } from './extBool'

/** 多文件 value/text 分隔符（避免 URL 查询串里的逗号） */
export const MEDIA_MULTI_SEP = '|'

/** File 缺省允许后缀（常见办公 / 压缩包） */
export const DEFAULT_FILE_ACCEPT_SUFFIXES = [
  '.pdf',
  '.doc',
  '.docx',
  '.xls',
  '.xlsx',
  '.ppt',
  '.pptx',
  '.txt',
  '.csv',
  '.zip',
  '.rar',
  '.7z',
] as const

/** Image 缺省 MIME */
export const DEFAULT_IMAGE_ACCEPT = 'image/jpeg,image/png,image/webp,image/gif'
export const DEFAULT_IMAGE_SUFFIXES = ['.jpg', '.jpeg', '.png', '.webp', '.gif'] as const

/** Video 缺省 MIME */
export const DEFAULT_VIDEO_ACCEPT = 'video/mp4,video/webm,video/quicktime,video/x-msvideo'
export const DEFAULT_VIDEO_SUFFIXES = ['.mp4', '.webm', '.mov', '.avi'] as const

/**
 * 宿主上传回传；落库只写 url→value、name→text。
 * id 仅供宿主删除时可选使用，不进 value。
 */
export interface SheetUploadRef {
  /** 访问地址（写入 value；多选用 | 拼接） */
  url: string
  /** 文件名（写入 text；多选用 | 拼接） */
  name: string
  /** 可选资源 id（不落库，删除时可回传宿主） */
  id?: string | null
  mime?: string | null
  size?: number | null
}

/** 解析后的媒体项（与 value/text 一一对应） */
export interface SheetMediaEntry {
  url: string
  name: string
}

export function isMediaControlType(controlType: ControlType | string): boolean {
  return controlType === 'Image' || controlType === 'File' || controlType === 'Video'
}

export function isImageControlType(controlType: ControlType | string): boolean {
  return controlType === 'Image'
}

export function isFileControlType(controlType: ControlType | string): boolean {
  return controlType === 'File'
}

export function isVideoControlType(controlType: ControlType | string): boolean {
  return controlType === 'Video'
}

/** 解析 Multi：1=多文件 */
export function readMediaMulti(ext: ItemExtPropertiesData | null | undefined): boolean {
  return isFlagOn(toFlag(ext?.Multi, 0))
}

/** 上限：显式 MaxCount > 0 优先；否则 Multi→9 / 单→1 */
export function readMediaMaxCount(ext: ItemExtPropertiesData | null | undefined): number {
  const raw = ext?.MaxCount
  if (typeof raw === 'number' && Number.isFinite(raw) && raw > 0) {
    return Math.floor(raw)
  }
  return readMediaMulti(ext) ? 9 : 1
}

/** 规范化后缀列表（小写、带点） */
export function normalizeSuffixList(raw: string | null | undefined): string[] {
  if (!raw?.trim()) return []
  const parts = raw.split(/[,;|\s]+/).map((s) => s.trim().toLowerCase()).filter(Boolean)
  return parts.map((s) => (s.startsWith('.') ? s : `.${s}`))
}

export function readFileAcceptSuffixes(ext: ItemExtPropertiesData | null | undefined): string[] {
  const custom = normalizeSuffixList(ext?.AcceptSuffixes ?? null)
  if (custom.length) return custom
  return [...DEFAULT_FILE_ACCEPT_SUFFIXES]
}

/** 供 &lt;input accept&gt; / NUpload.accept */
export function mediaAcceptAttr(
  controlType: ControlType | string,
  ext: ItemExtPropertiesData | null | undefined,
): string {
  if (isImageControlType(controlType)) return DEFAULT_IMAGE_ACCEPT
  if (isVideoControlType(controlType)) return DEFAULT_VIDEO_ACCEPT
  return readFileAcceptSuffixes(ext).join(',')
}

export function fileMatchesSuffixes(fileName: string, suffixes: string[]): boolean {
  const lower = fileName.trim().toLowerCase()
  const dot = lower.lastIndexOf('.')
  if (dot < 0) return false
  const ext = lower.slice(dot)
  return suffixes.includes(ext)
}

function splitMediaParts(raw: string | null | undefined): string[] {
  const t = raw?.trim()
  if (!t) return []
  return t.split(MEDIA_MULTI_SEP).map((s) => s.trim()).filter(Boolean)
}

/**
 * value=url(|url…)、text=name(|name…) → 条目列表。
 * 名称不足时用 url 末段或「附件」。
 */
export function parseMediaEntries(
  value: string | null | undefined,
  text?: string | null,
): SheetMediaEntry[] {
  const urls = splitMediaParts(value)
  if (!urls.length) return []
  const names = splitMediaParts(text)
  return urls.map((url, i) => {
    const name = names[i]?.trim()
    if (name) return { url, name }
    const slash = url.replace(/\\/g, '/').split('/').pop() || ''
    const bare = slash.split('?')[0] || ''
    return { url, name: bare || '附件' }
  })
}

/** 条目 → value(url|…)+text(name|…)；空则均为 null */
export function serializeMediaEntries(list: Array<SheetMediaEntry | SheetUploadRef>): {
  value: string | null
  text: string | null
} {
  const cleaned = list
    .map((r) => ({
      url: String(r.url ?? '').trim(),
      name: String(r.name ?? '').trim(),
    }))
    .filter((r) => r.url)
  if (!cleaned.length) return { value: null, text: null }
  return {
    value: cleaned.map((r) => r.url).join(MEDIA_MULTI_SEP),
    text: cleaned.map((r) => r.name || '附件').join(MEDIA_MULTI_SEP),
  }
}

/** 媒体字段是否未填（看 value 是否有 url） */
export function isMediaValueEmpty(raw: string | null | undefined): boolean {
  return splitMediaParts(raw).length === 0
}
