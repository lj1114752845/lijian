import { ref } from 'vue'
import { listMetadataLookups } from '../api/lookup'
import { normalizeCssColor } from '../data/riskTagDefaults'
import {
  NURSE_LEVEL_DEFAULT_BG,
  NURSE_LEVEL_DEFAULT_FG,
  contrastOnBg,
  normalizeNurseLevelCode,
} from '../data/nurseLevelDefaults'

type LevelStyle = { bg: string; fg: string; name: string }

const styleByKey = ref<Record<string, LevelStyle>>({})
let loading: Promise<void> | null = null
let loaded = false

function put(map: Record<string, LevelStyle>, key: string, style: LevelStyle) {
  const k = key.trim()
  if (!k) return
  map[k] = style
  map[k.toUpperCase()] = style
}

async function ensureLoaded() {
  if (loaded) return
  if (loading) {
    await loading
    return
  }
  loading = (async () => {
    const map: Record<string, LevelStyle> = {}
    try {
      const rows = await listMetadataLookups('NURSE_LEVEL')
      for (const row of rows) {
        const canon = normalizeNurseLevelCode(row.code) ?? row.code.trim().toUpperCase()
        if (!canon) continue
        const customBg = normalizeCssColor(row.reserved1)
        const bg = customBg ?? NURSE_LEVEL_DEFAULT_BG[canon] ?? '#E8F4FC'
        const fg = customBg
          ? contrastOnBg(customBg)
          : (NURSE_LEVEL_DEFAULT_FG[canon] ?? '#128FC9')
        const style: LevelStyle = {
          bg,
          fg,
          name: row.name?.trim() || canon,
        }
        put(map, canon, style)
        put(map, row.code, style)
        if (row.name?.trim()) put(map, row.name, style)
      }
    } catch {
      // 查表失败 → 仅内置默认码
    }
    for (const [code, bg] of Object.entries(NURSE_LEVEL_DEFAULT_BG)) {
      if (map[code]) continue
      put(map, code, {
        bg,
        fg: NURSE_LEVEL_DEFAULT_FG[code] ?? contrastOnBg(bg),
        name: code,
      })
    }
    styleByKey.value = map
    loaded = true
    loading = null
  })()
  await loading
}

function lookup(raw: string | null | undefined): LevelStyle | null {
  const key = (raw ?? '').trim()
  if (!key) return null
  void ensureLoaded()
  const canon = normalizeNurseLevelCode(key)
  return (
    styleByKey.value[key] ??
    styleByKey.value[key.toUpperCase()] ??
    (canon ? styleByKey.value[canon] : undefined) ??
    null
  )
}

/** 背景色：元数据 reserved1 > 内置默认 */
export function resolveNurseLevelBg(codeOrName: string | null | undefined): string {
  const hit = lookup(codeOrName)
  if (hit) return hit.bg
  const canon = normalizeNurseLevelCode(codeOrName)
  if (canon && NURSE_LEVEL_DEFAULT_BG[canon]) return NURSE_LEVEL_DEFAULT_BG[canon]
  return '#E8F4FC'
}

export function resolveNurseLevelFg(codeOrName: string | null | undefined): string {
  const hit = lookup(codeOrName)
  if (hit) return hit.fg
  const canon = normalizeNurseLevelCode(codeOrName)
  if (canon && NURSE_LEVEL_DEFAULT_FG[canon]) return NURSE_LEVEL_DEFAULT_FG[canon]
  return '#128FC9'
}

/** 展示名：元数据 name；未命中则原样 */
export function resolveNurseLevelName(
  careLevelCode: string | null | undefined,
  careLevel?: string | null,
): string {
  const hit = lookup(careLevelCode) ?? lookup(careLevel)
  if (hit?.name) return hit.name
  const fallback = (careLevel ?? '').trim() || (careLevelCode ?? '').trim()
  return fallback
}

export function useNurseLevelColors() {
  void ensureLoaded()
  return {
    resolveNurseLevelBg,
    resolveNurseLevelFg,
    resolveNurseLevelName,
    ensureLoaded,
  }
}

export async function reloadNurseLevelColors() {
  loaded = false
  loading = null
  styleByKey.value = {}
  await ensureLoaded()
}
