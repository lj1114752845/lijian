import { computed, ref } from 'vue'
import type { CascaderOption } from 'naive-ui'
import { listBedWards, type BedWard } from '../api/bed'
import { ApiError } from '../api/http'
import { createUiNotice } from '../utils/uiNotice'

const STORAGE_KEY = 'nursing.maintainWardCode'

/**
 * 数据维护页专用病区选择：与顶栏工作范围解耦。
 * - 可选账号数据范围内全部病区（listBedWards）
 * - 不回写顶栏 / defaultDept
 * - 维护页之间共享同一选中病区（sessionStorage）
 */
let shared: ReturnType<typeof createMaintainWard> | null = null

export function useMaintainWard() {
  if (!shared) shared = createMaintainWard()
  return shared
}

function createMaintainWard() {
  const uiNotice = createUiNotice()
  const wards = ref<BedWard[]>([])
  const loading = ref(false)
  const selectedCode = ref(readStored() || '')
  let loadPromise: Promise<void> | null = null

  const wardCode = computed(() => {
    const list = wards.value
    if (!list.length) return ''
    if (list.some((w) => w.code === selectedCode.value)) return selectedCode.value
    return list[0]!.code
  })

  const wardName = computed(() => {
    const code = wardCode.value
    return wards.value.find((w) => w.code === code)?.name || ''
  })

  const cascaderOptions = computed<CascaderOption[]>(() => {
    const groups = new Map<string, { label: string; children: CascaderOption[] }>()
    const orphans: CascaderOption[] = []
    for (const w of wards.value) {
      const leaf: CascaderOption = { label: w.name, value: w.code }
      const parentKey = w.parentId != null ? `d-${w.parentId}` : ''
      const parentLabel = w.parentName?.trim()
      if (parentKey && parentLabel) {
        let g = groups.get(parentKey)
        if (!g) {
          g = { label: parentLabel, children: [] }
          groups.set(parentKey, g)
        }
        g.children.push(leaf)
      } else {
        orphans.push(leaf)
      }
    }
    const roots: CascaderOption[] = [...groups.values()].map((g) => ({
      label: g.label,
      value: `dept:${g.label}`,
      disabled: true,
      children: g.children,
    }))
    return [...roots, ...orphans]
  })

  function syncSelection(preferred?: string | null) {
    const list = wards.value
    if (!list.length) {
      selectedCode.value = ''
      return
    }
    const candidates = [selectedCode.value, preferred, readStored()].filter(Boolean) as string[]
    const hit = candidates.find((c) => list.some((w) => w.code === c))
    selectedCode.value = hit ?? list[0]!.code
    writeStored(selectedCode.value)
  }

  async function loadWards(preferredCode?: string | null) {
    if (loadPromise) {
      await loadPromise
      if (preferredCode) syncSelection(preferredCode)
      return
    }
    loading.value = true
    loadPromise = (async () => {
      try {
        wards.value = await listBedWards()
        syncSelection(preferredCode)
      } catch (e) {
        wards.value = []
        selectedCode.value = ''
        uiNotice.error(e instanceof ApiError ? e.message : '加载病区失败')
      } finally {
        loading.value = false
        loadPromise = null
      }
    })()
    return loadPromise
  }

  function setWardByCode(code: string | null) {
    if (!code || code === wardCode.value) return
    const bed = wards.value.find((w) => w.code === code)
    if (!bed) {
      uiNotice.warning('病区不在可选范围内')
      return
    }
    selectedCode.value = bed.code
    writeStored(bed.code)
  }

  return {
    wards,
    uiNotice,
    loading,
    wardCode,
    wardName,
    cascaderOptions,
    loadWards,
    setWardByCode,
  }
}

function readStored(): string {
  try {
    return sessionStorage.getItem(STORAGE_KEY) || ''
  } catch {
    return ''
  }
}

function writeStored(code: string) {
  try {
    if (code) sessionStorage.setItem(STORAGE_KEY, code)
    else sessionStorage.removeItem(STORAGE_KEY)
  } catch {
    /* ignore */
  }
}
