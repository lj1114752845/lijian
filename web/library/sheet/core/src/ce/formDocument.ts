/**
 * 填写 / 预览：版式表格只作排版容器，禁止行列工具与结构调整。
 * 配置态（Designer）不要调用 withCeFormLockedTables；请用 withCeDesignerEditableTables。
 */
import { CE_REQUIRED_BRACKET_COLOR } from './requiredMark'

export function withCeFormLockedTables(document: unknown): unknown {
  if (document == null) return document
  if (Array.isArray(document)) return document.map(lockTableInElement)
  if (typeof document !== 'object') return document

  const src = document as Record<string, unknown>
  const out: Record<string, unknown> = { ...src }
  for (const zone of ['main', 'header', 'footer', 'data'] as const) {
    if (Array.isArray(out[zone])) {
      out[zone] = (out[zone] as unknown[]).map(lockTableInElement)
    }
  }
  if (out.data && typeof out.data === 'object' && !Array.isArray(out.data)) {
    out.data = withCeFormLockedTables(out.data)
  }
  return out
}

/**
 * 配置态：打开文档时去掉 tableToolDisabled，允许拖拽列宽 / 表格工具。
 * 填写态仍由 withCeFormLockedTables 重新锁上。
 */
export function withCeDesignerEditableTables(document: unknown): unknown {
  if (document == null) return document
  if (Array.isArray(document)) return document.map(unlockTableInElement)
  if (typeof document !== 'object') return document

  const src = document as Record<string, unknown>
  const out: Record<string, unknown> = { ...src }
  for (const zone of ['main', 'header', 'footer', 'data'] as const) {
    if (Array.isArray(out[zone])) {
      out[zone] = (out[zone] as unknown[]).map(unlockTableInElement)
    }
  }
  if (out.data && typeof out.data === 'object' && !Array.isArray(out.data)) {
    out.data = withCeDesignerEditableTables(out.data)
  }
  return out
}

function unlockTableInElement(el: unknown): unknown {
  if (el == null || typeof el !== 'object') return el
  if (Array.isArray(el)) return el.map(unlockTableInElement)

  const o = { ...(el as Record<string, unknown>) }
  if (String(o.type ?? '').toLowerCase() === 'table') {
    delete o.tableToolDisabled
  }
  for (const key of ['value', 'valueList'] as const) {
    if (Array.isArray(o[key])) {
      o[key] = (o[key] as unknown[]).map(unlockTableInElement)
    }
  }
  if (Array.isArray(o.trList)) {
    o.trList = (o.trList as unknown[]).map((tr) => {
      if (tr == null || typeof tr !== 'object') return tr
      const row = { ...(tr as Record<string, unknown>) }
      if (Array.isArray(row.tdList)) {
        row.tdList = (row.tdList as unknown[]).map((td) => {
          if (td == null || typeof td !== 'object') return td
          const cell = { ...(td as Record<string, unknown>) }
          if (Array.isArray(cell.value)) {
            cell.value = (cell.value as unknown[]).map(unlockTableInElement)
          }
          if (Array.isArray(cell.valueList)) {
            cell.valueList = (cell.valueList as unknown[]).map(unlockTableInElement)
          }
          return cell
        })
      }
      return row
    })
  }
  return o
}

function lockTableInElement(el: unknown): unknown {
  if (el == null || typeof el !== 'object') return el
  if (Array.isArray(el)) return el.map(lockTableInElement)

  const o = { ...(el as Record<string, unknown>) }
  if (String(o.type ?? '').toLowerCase() === 'table') {
    o.tableToolDisabled = true
  }
  // 填写态：空控件上 Backspace/Delete 不得整控件删除（CE removeControl）
  if (o.control && typeof o.control === 'object' && !Array.isArray(o.control)) {
    o.control = {
      ...(o.control as Record<string, unknown>),
      deletable: false,
    }
  }
  for (const key of ['value', 'valueList'] as const) {
    if (Array.isArray(o[key])) {
      o[key] = (o[key] as unknown[]).map(lockTableInElement)
    }
  }
  if (Array.isArray(o.trList)) {
    o.trList = (o.trList as unknown[]).map((tr) => {
      if (tr == null || typeof tr !== 'object') return tr
      const row = { ...(tr as Record<string, unknown>) }
      if (Array.isArray(row.tdList)) {
        row.tdList = (row.tdList as unknown[]).map((td) => {
          if (td == null || typeof td !== 'object') return td
          const cell = { ...(td as Record<string, unknown>) }
          // 禁止拆合/删单元格；单元格内控件仍由 control.disabled 管可填性
          cell.deletable = false
          if (Array.isArray(cell.value)) {
            cell.value = (cell.value as unknown[]).map(lockTableInElement)
          }
          if (Array.isArray(cell.valueList)) {
            cell.valueList = (cell.valueList as unknown[]).map(lockTableInElement)
          }
          return cell
        })
      }
      return row
    })
  }
  return o
}

/** 只读控件底色（CE IControlOption.disabledBackgroundColor / highlight） */
export const CE_READONLY_HIGHLIGHT = '#EEF1F5'

/**
 * 填写/预览用 control 选项：不可见括号 + 只读底色 + 必填星着色。
 * 官方：disabled 控件走 disabledBackgroundColor；prefix 色走 bracketColor。
 */
export function ceFormControlOption(
  host?: Record<string, unknown> | null,
): Record<string, unknown> {
  return {
    disabledBackgroundColor: CE_READONLY_HIGHLIGHT,
    ...(host ?? {}),
    // 括号/必填星颜色与边界必须最后盖住宿主，避免被冲掉
    bracketColor: CE_REQUIRED_BRACKET_COLOR,
    prefix: '\u2060',
    postfix: '\u2060',
  }
}

/** 填写态 Editor.modeRule：禁止 Backspace/Delete 整控件删除 */
export function ceFormModeRule(
  host?: Record<string, unknown> | null,
): Record<string, unknown> {
  const base = host && typeof host === 'object' ? { ...host } : {}
  const form =
    base.form && typeof base.form === 'object' && !Array.isArray(base.form)
      ? { ...(base.form as Record<string, unknown>) }
      : {}
  form.controlDeletableDisabled = true
  return { ...base, form }
}
