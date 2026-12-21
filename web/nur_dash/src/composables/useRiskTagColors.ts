import { ref } from 'vue'
import { listMetadataLookups } from '../api/lookup'
import { normalizeCssColor, RISK_TAG_FALLBACK_BG } from '../data/riskTagDefaults'

/** 仅缓存元数据里配置了合法 reserved1 的条目（name / code） */
const bgByKey = ref<Record<string, string>>({})
let loading: Promise<void> | null = null
let loaded = false

function put(map: Record<string, string>, key: string, bg: string) {
  const k = key.trim()
  if (!k) return
  map[k] = bg
  map[k.toUpperCase()] = bg
}

async function ensureLoaded() {
  if (loaded) return
  if (loading) {
    await loading
    return
  }
  loading = (async () => {
    const map: Record<string, string> = {}
    try {
      const rows = await listMetadataLookups('RISK_TAG')
      for (const row of rows) {
        const bg = normalizeCssColor(row.reserved1)
        if (!bg) continue
        put(map, row.name, bg)
        put(map, row.code, bg)
      }
    } catch {
      // 查表失败 → 全部走红色默认
    }
    bgByKey.value = map
    loaded = true
    loading = null
  })()
  await loading
}

/** 元数据 reserved1 > 红色默认 */
export function resolveRiskTagBg(tag: string): string {
  const key = tag.trim()
  if (!key) return RISK_TAG_FALLBACK_BG
  void ensureLoaded()
  return bgByKey.value[key] ?? bgByKey.value[key.toUpperCase()] ?? RISK_TAG_FALLBACK_BG
}

export function useRiskTagColors() {
  void ensureLoaded()
  return { resolveRiskTagBg, ensureLoaded }
}

export async function reloadRiskTagColors() {
  loaded = false
  loading = null
  bgByKey.value = {}
  await ensureLoaded()
}
