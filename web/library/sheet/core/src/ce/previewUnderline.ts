import { toFlag } from '../utils/extBool'
import type { SheetExtPropertiesData } from '../types/config'
import type { CeEditorHandle } from './types'

/**
 * 预览态是否隐藏控件下划线。
 * Sheet.extProperties.HideUnderlineInPreview；缺省 true。
 */
export function shouldHideUnderlineInPreview(
  ext?: SheetExtPropertiesData | null,
): boolean {
  return toFlag(ext?.HideUnderlineInPreview, 1) === 1
}

/** 预览态：按 Sheet 扩展关掉所有 CE 控件下划线（不改配置态文档） */
export function applyPreviewUnderlinePolicy(
  editor: CeEditorHandle,
  ext?: SheetExtPropertiesData | null,
): void {
  if (!shouldHideUnderlineInPreview(ext)) return
  const list = editor.getControlList()
  const seen = new Set<string>()
  const updates: Array<{
    conceptId?: string
    id?: string
    properties: { underline: false }
  }> = []
  for (const c of list) {
    const key = (c.conceptId?.trim() || c.id?.trim() || '').trim()
    if (!key || seen.has(key)) continue
    seen.add(key)
    updates.push({
      ...(c.conceptId ? { conceptId: c.conceptId } : {}),
      ...(c.id ? { id: c.id } : {}),
      properties: { underline: false },
    })
  }
  if (updates.length > 0) editor.setControlProperties(updates)
}
