/**
 * CE 版式页眉区（`doc.header`）的结构工具。
 *
 * canvas-editor 原生支持三区文档 `{ header, main, footer }`，页眉由渲染层按页重复。
 *
 * **本包只处理结构，不提供任何默认页眉内容**：页眉里写哪些字段、多大字号是
 * 各业务的展示口径（护理是姓名/性别/床号…，换个项目就未必），所以
 * 「默认页眉」由宿主自己定义并写入，库里不预置、也不自动填充。
 *
 * 是否允许编辑由 GUI 轨控制（填写/打印态必须 editable=false）。
 */

/** 页眉区里唯一一个空段落：`header` 非空才有行高，才能点出光标 */
export const EMPTY_HEADER_LINE: Readonly<Record<string, unknown>> = { value: '\n' }

/** 文档是否已有可见页眉内容 */
export function hasHeaderArea(doc: unknown): boolean {
  if (doc == null || typeof doc !== 'object' || Array.isArray(doc)) return false
  const header = (doc as Record<string, unknown>).header
  if (!Array.isArray(header) || header.length === 0) return false
  return header.some((el) => {
    if (el == null || typeof el !== 'object') return false
    const o = el as Record<string, unknown>
    const value = typeof o.value === 'string' ? o.value : ''
    return value.trim().length > 0 || (o.type != null && String(o.type) !== '')
  })
}

/** 整体替换页眉内容；传 null 表示清空页眉区（高度归零） */
export function setHeaderArea(doc: unknown, header: unknown[] | null): unknown {
  const base: Record<string, unknown> =
    doc == null || typeof doc !== 'object' || Array.isArray(doc)
      ? { main: Array.isArray(doc) ? cloneJson(doc) : [] }
      : (cloneJson(doc) as Record<string, unknown>)
  if (header == null || header.length === 0) {
    delete base.header
    return base
  }
  base.header = cloneJson(header)
  return base
}

function cloneJson<T>(v: T): T {
  return JSON.parse(JSON.stringify(v)) as T
}
