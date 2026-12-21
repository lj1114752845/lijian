/**
 * CE form 模式依赖 PREFIX/POSTFIX 元素定位可编辑区。
 * 空串会丢边界 → 无法输入；可见 `{}` 影响填写观感。
 *
 * 注意：不可用 U+200B（零宽空格）——CE 内部把它当换行符（`\n` ↔ `\u200b`）。
 * 填写/预览用 U+2060 WORD JOINER：有边界、肉眼不可见、不会触发布局换行。
 */
import { CE_REQUIRED_BRACKET_COLOR } from './requiredMark'

export const CE_INVISIBLE_BRACKET = '\u2060'

/** 编辑器 options.control：新展开控件用不可见前后缀；bracketColor 供必填星着色 */
export function ceInvisibleBracketControlOption(
  host?: Record<string, unknown> | null,
): Record<string, unknown> {
  return {
    ...(host ?? {}),
    bracketColor: CE_REQUIRED_BRACKET_COLOR,
    prefix: CE_INVISIBLE_BRACKET,
    postfix: CE_INVISIBLE_BRACKET,
  }
}

/** 可见括号 / 空串 / CE 误用换行符 U+200B → 一律换成 WORD JOINER */
const BAD_BRACKET = new Set(['{', '}', '', '\u200b'])

function shouldReplaceBracket(v: unknown): boolean {
  if (v == null) return true
  if (typeof v !== 'string') return false
  return BAD_BRACKET.has(v)
}

function rewriteElementBrackets(el: unknown): unknown {
  if (el == null || typeof el !== 'object') return el
  if (Array.isArray(el)) return el.map(rewriteElementBrackets)

  const o = { ...(el as Record<string, unknown>) }
  const comp = String(o.controlComponent ?? '').toLowerCase()
  if (comp === 'prefix' || comp === 'postfix') {
    // PREFIX/POSTFIX 整段都是边界符；配置态 `{}` 或误用的 `\u200b` 一律换成 WORD JOINER
    o.value = CE_INVISIBLE_BRACKET
  }
  if (o.control && typeof o.control === 'object' && !Array.isArray(o.control)) {
    const c = { ...(o.control as Record<string, unknown>) }
    if (shouldReplaceBracket(c.prefix)) c.prefix = CE_INVISIBLE_BRACKET
    if (shouldReplaceBracket(c.postfix)) c.postfix = CE_INVISIBLE_BRACKET
    o.control = c
  }
  for (const key of ['value', 'valueList'] as const) {
    if (Array.isArray(o[key])) {
      o[key] = (o[key] as unknown[]).map(rewriteElementBrackets)
    }
  }
  return o
}

/**
 * 把已展开文档里的可见 `{}` / 误用的 `\u200b` 改成 WORD JOINER，供填写/预览加载。
 * 配置态文档不要调用。
 */
export function withCeInvisibleBrackets(document: unknown): unknown {
  if (document == null) return document
  if (Array.isArray(document)) return document.map(rewriteElementBrackets)
  if (typeof document !== 'object') return document

  const src = document as Record<string, unknown>
  const out: Record<string, unknown> = { ...src }
  for (const zone of ['main', 'header', 'footer', 'data'] as const) {
    if (Array.isArray(out[zone])) {
      out[zone] = (out[zone] as unknown[]).map(rewriteElementBrackets)
    }
  }
  if (out.data && typeof out.data === 'object' && !Array.isArray(out.data)) {
    out.data = withCeInvisibleBrackets(out.data)
  }
  return out
}
