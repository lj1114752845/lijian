/**
 * CE 只有 tableToolDisabled（整表工具开/关），没有「只许拖列宽、不许插/删行列」。
 * TableSheet 列=子文书字段，配置态拦截结构变更命令；列宽拖拽走 TableTool 边框，不经这些命令。
 */
import type { CanvasEditorInstance } from '../adapter/createCanvasEditorHandle'

const BLOCKED_COMMANDS = [
  'executeInsertTableTopRow',
  'executeInsertTableBottomRow',
  'executeInsertTableLeftCol',
  'executeInsertTableRightCol',
  'executeDeleteTableRow',
  'executeDeleteTableCol',
  'executeMergeTableCell',
  'executeCancelMergeTableCell',
  'executeSplitVerticalTableCell',
  'executeSplitHorizontalTableCell',
] as const

function isTableSheetElement(el: unknown): boolean {
  if (!el || typeof el !== 'object') return false
  const ext = (el as { extension?: unknown }).extension
  if (!ext || typeof ext !== 'object') return false
  const o = ext as { tableSheet?: unknown; parentItemCode?: unknown }
  if (Number(o.tableSheet) === 1) return true
  return String(o.parentItemCode ?? '').trim().length > 0
}

function isRangeInTableSheet(inst: CanvasEditorInstance): boolean {
  try {
    const ctx = (
      inst.command as {
        getRangeContext?: () => {
          isTable?: boolean
          tableElement?: unknown
        } | null
      }
    ).getRangeContext?.()
    if (!ctx?.isTable) return false
    return isTableSheetElement(ctx.tableElement)
  } catch {
    return false
  }
}

/** 挂到设计器 Editor：TableSheet 内禁止 CE 插/删行列与拆合（保留拖宽） */
export function installTableSheetStructureGuard(inst: CanvasEditorInstance): void {
  const cmd = inst.command as Record<string, unknown>
  for (const name of BLOCKED_COMMANDS) {
    const orig = cmd[name]
    if (typeof orig !== 'function') continue
    const bound = orig as (...args: unknown[]) => unknown
    cmd[name] = (...args: unknown[]) => {
      if (isRangeInTableSheet(inst)) return undefined
      return bound.apply(cmd, args)
    }
  }
}
