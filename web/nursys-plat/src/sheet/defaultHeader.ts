/**
 * 默认页眉（**宿主定义**，不属于 `@sheet/core`）。
 *
 * 页眉已改为「每个文书 CE 版式自带的 `doc.header`」（canvas-editor 原生三区文档，
 * 每页重复），不再有全院公共页眉，也不在渲染时往正文顶部拼。
 *
 * 页眉里写哪些字段、多大字号，是护理业务口径，所以内容定义留在宿主：
 * 这里只产出普通元素数组，不依赖、也不加载 CE 引擎。
 *
 * 写入的占位符（`{{PatientName}}` 等）由渲染路径 `fillPlaceholders` 展开，
 * 设计器和库里存的始终是占位符原文。
 */

/** 信息行槽位：与引擎 `$Param` 同源（PascalCase） */
export const DEFAULT_HEADER_SLOTS: ReadonlyArray<readonly [label: string, key: string]> = [
  ['姓名', 'PatientName'],
  ['性别', 'Gender'],
  ['年龄', 'AgeText'],
  ['病区', 'WardName'],
  ['床号', 'BedNo'],
  ['诊疗号', 'CureNo'],
]

/**
 * 默认页眉元素：居中标题 `{{SheetName}}` + 信息行。
 *
 * **末尾不留空段落**：页眉区高度会整体下推正文起点
 * （canvas-editor `getExtraHeight = header.top + 页眉高度 - 上边距`），
 * header 里多几个 `\n`，页眉与正文之间就是几行空白，故收在最后一个槽位上。
 */
export function buildDefaultHeader(): Array<Record<string, unknown>> {
  const header: Array<Record<string, unknown>> = [
    { value: '{{SheetName}}', size: 18, bold: true, rowFlex: 'center' },
    { value: '\n' },
  ]
  DEFAULT_HEADER_SLOTS.forEach(([label, key], idx) => {
    if (idx > 0) header.push({ value: '　　', size: 14 })
    header.push({ value: `${label} `, size: 14 })
    header.push({ value: `{{${key}}}`, size: 14 })
  })
  return header
}

/** 文档是否已有可见页眉内容（只有空行/空串不算） */
export function hasVisibleHeader(doc: unknown): boolean {
  if (doc == null || typeof doc !== 'object' || Array.isArray(doc)) return false
  const header = (doc as Record<string, unknown>).header
  if (!Array.isArray(header) || header.length === 0) return false
  return header.some((el) => {
    if (el == null || typeof el !== 'object') return false
    const o = el as Record<string, unknown>
    if (o.type != null && String(o.type) !== '') return true
    return String(o.value ?? '').trim().length > 0
  })
}

/**
 * 把默认页眉写进版式（覆盖已有的 `header`，正文 `main` 与 `page` 等字段原样保留）。
 * 返回新对象，不修改入参——设计器是靠 `v-model:document` 整体替换来重绘的。
 */
export function fillDefaultHeader(doc: unknown): Record<string, unknown> {
  const base: Record<string, unknown> =
    doc == null || typeof doc !== 'object' || Array.isArray(doc)
      ? { main: Array.isArray(doc) ? cloneJson(doc) : [] }
      : (cloneJson(doc) as Record<string, unknown>)
  base.header = buildDefaultHeader()
  return base
}

function cloneJson<T>(v: T): T {
  return JSON.parse(JSON.stringify(v)) as T
}
