/** 规范 CE 版式：现行契约为 `{ main: [...] }`；非法形态回空白纸；返回可 structuredClone 的纯对象。 */
export function normalizeCeDocument(raw: unknown): unknown {
  if (raw == null || raw === '') return { main: [] }
  if (typeof raw === 'string') {
    try {
      return normalizeCeDocument(JSON.parse(raw) as unknown)
    } catch {
      return { main: [] }
    }
  }
  if (Array.isArray(raw)) {
    return { main: [] }
  }
  if (typeof raw === 'object') {
    try {
      return JSON.parse(JSON.stringify(raw)) as unknown
    } catch {
      return { main: [] }
    }
  }
  return { main: [] }
}

export function stringifyCeDocument(doc: unknown): string {
  return JSON.stringify(doc ?? { main: [] })
}
