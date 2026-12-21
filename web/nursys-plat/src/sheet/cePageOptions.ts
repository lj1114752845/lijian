import { getSheetCePage } from '../api/lookup'

/** 与 canvas-editor / sheet-core 默认一致 */
export const CE_DEFAULT_PAGE_MARGINS = [100, 120, 100, 120] as const

let cachedMargins: number[] | null = null
let inflight: Promise<number[]> | null = null

/** 登录后拉取系统配置 SHEET.PAGE_MARGINS；失败回落默认。会话内缓存。 */
export async function loadCePageMargins(opts?: { force?: boolean }): Promise<number[]> {
  if (!opts?.force && cachedMargins) return cachedMargins
  if (!opts?.force && inflight) return inflight
  inflight = (async () => {
    try {
      const page = await getSheetCePage()
      const m = page?.margins
      if (
        Array.isArray(m) &&
        m.length === 4 &&
        m.every((n) => Number.isFinite(Number(n)) && Number(n) >= 0 && Number(n) <= 500)
      ) {
        cachedMargins = m.map((n) => Math.floor(Number(n)))
      } else {
        cachedMargins = [...CE_DEFAULT_PAGE_MARGINS]
      }
    } catch {
      cachedMargins = [...CE_DEFAULT_PAGE_MARGINS]
    } finally {
      inflight = null
    }
    return cachedMargins!
  })()
  return inflight
}

/** 合并 margins 到 CE editorOptions（不改动其它字段） */
export function withCePageMargins(
  base: Record<string, unknown> | null | undefined,
  margins: number[],
): Record<string, unknown> {
  return { ...(base ?? {}), margins: [...margins] }
}
