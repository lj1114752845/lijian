import { computed, ref } from 'vue'

/**
 * 大屏全局变量 MAP：面板存过参数用 `@WardCode` 等形式引用。
 * 现阶段写入 WardCode（当前选中病区 code）。
 */
const vars = ref<Record<string, string>>({})

export function useDashVars() {
  const map = computed(() => ({ ...vars.value }))

  function setVar(key: string, value: string | null | undefined) {
    const k = key.trim()
    if (!k) return
    const next = { ...vars.value }
    const v = (value ?? '').trim()
    if (!v) delete next[k]
    else next[k] = v
    vars.value = next
  }

  function setVars(patch: Record<string, string | null | undefined>) {
    const next = { ...vars.value }
    for (const [key, value] of Object.entries(patch)) {
      const k = key.trim()
      if (!k) continue
      const v = (value ?? '').trim()
      if (!v) delete next[k]
      else next[k] = v
    }
    vars.value = next
  }

  return { map, setVar, setVars }
}
