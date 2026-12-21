import { computed, ref, watch, type Ref } from 'vue'
import type { CascaderOption } from 'naive-ui'
import { listBedWards, type BedWard } from '../api/bed'
import { ApiError } from '../api/http'
import type { AuthSession } from '../api/types'
import { injectSession, useSession } from './useSession'

type WorkingWardFeedback = {
  type: 'error' | 'info' | 'warning'
  message: string
}

/**
 * 顶栏当前范围（科室或病区）+ 模块工作病区。
 * - 顶栏=病区：模块只能用该病区
 * - 顶栏=科室：模块可选该科室下病区
 */
let shared: ReturnType<typeof createWorkingWard> | null = null

export function useWorkingWard() {
  if (!shared) shared = createWorkingWard()
  return shared
}

function createWorkingWard() {
  let sessionRef: Ref<AuthSession | null>
  try {
    const s = injectSession()
    sessionRef = s.session
  } catch {
    const s = useSession()
    sessionRef = s.session
  }

  const wards = ref<BedWard[]>([])
  const loading = ref(false)
  const feedback = ref<WorkingWardFeedback | null>(null)
  const switching = ref(false)
  /** 模块内选中的病区 code（顶栏为科室时在本病区列表内切换） */
  const moduleWardCode = ref('')
  let loadPromise: Promise<void> | null = null

  const scopes = computed(() => sessionRef.value?.user.scopes ?? [])

  const currentScope = computed(() => {
    const list = scopes.value
    const id = sessionRef.value?.user.defaultDeptId
    if (id != null) {
      const hit = list.find((s) => s.id === id)
      if (hit) return hit
    }
    return list.find((s) => s.type.toUpperCase() === 'WARD') ?? list[0] ?? null
  })

  const topIsWard = computed(() => currentScope.value?.type.toUpperCase() === 'WARD')
  const topIsDept = computed(() => currentScope.value?.type.toUpperCase() === 'DEPT')

  /** 顶栏范围内可选病区（业务 BedWard） */
  const availableWards = computed(() => {
    const scope = currentScope.value
    if (!scope) return [] as BedWard[]
    if (scope.type.toUpperCase() === 'WARD') {
      const hit =
        wards.value.find((w) => w.id === scope.code) ||
        wards.value.find((w) => w.code === scope.code)
      return hit ? [hit] : []
    }
    // 科室：其下病区（parentId 可能是 number/string，用 ==）
    return wards.value.filter((w) => w.parentId != null && Number(w.parentId) === Number(scope.id))
  })

  const currentWard = computed(() => {
    const code = moduleWardCode.value || wardCodeFromList()
    return (
      availableWards.value.find((w) => w.code === code || w.id === code) ??
      availableWards.value[0] ??
      null
    )
  })

  function wardCodeFromList(): string {
    const list = availableWards.value
    if (!list.length) return ''
    if (topIsWard.value) return list[0]!.code
    const hit = list.find((w) => w.code === moduleWardCode.value || w.id === moduleWardCode.value)
    return hit?.code ?? list[0]!.code
  }

  const wardCode = computed(() => currentWard.value?.code ?? '')

  /** 当前病区可匹配的全部标识（his_code + sys code），供床位卡过滤 */
  const wardMatchKeys = computed(() => {
    const w = currentWard.value
    if (!w) return new Set<string>()
    return new Set([w.code, w.id].map((s) => s.trim()).filter(Boolean))
  })

  const wardName = computed(() => currentWard.value?.name || '')

  const wardLocked = computed(() => topIsWard.value)

  const cascaderOptions = computed<CascaderOption[]>(() => {
    const list = availableWards.value
    if (topIsWard.value || list.length <= 1) {
      return list.map((w) => ({ label: w.name, value: w.code }))
    }
    // 顶栏科室：仍按科室分组展示（通常只有一组）
    const groups = new Map<string, { label: string; children: CascaderOption[] }>()
    const orphans: CascaderOption[] = []
    for (const w of list) {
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

  function syncModuleWard() {
    const list = availableWards.value
    if (!list.length) {
      moduleWardCode.value = ''
      return
    }
    if (topIsWard.value) {
      moduleWardCode.value = list[0]!.code
      return
    }
    if (!list.some((w) => w.code === moduleWardCode.value || w.id === moduleWardCode.value)) {
      moduleWardCode.value = list[0]!.code
    } else {
      // 统一存业务 code（his）
      const hit = list.find((w) => w.code === moduleWardCode.value || w.id === moduleWardCode.value)
      if (hit) moduleWardCode.value = hit.code
    }
  }

  watch([currentScope, wards], () => syncModuleWard(), { immediate: true })

  function setFeedback(type: WorkingWardFeedback['type'], message: string) {
    feedback.value = { type, message }
  }

  async function loadWards() {
    if (loadPromise) return loadPromise
    loading.value = true
    loadPromise = (async () => {
      try {
        wards.value = await listBedWards()
        syncModuleWard()
      } catch (e) {
        wards.value = []
        setFeedback('error', e instanceof ApiError ? e.message : '加载病区失败')
      } finally {
        loading.value = false
        loadPromise = null
      }
    })()
    return loadPromise
  }

  /**
   * 模块内切换病区。
   * 顶栏已是病区时不可改；顶栏是科室时只改模块选中，不改顶栏。
   */
  function setWardByCode(code: string | number | Array<string | number> | null) {
    const raw = Array.isArray(code) ? code[code.length - 1] : code
    if (raw == null || raw === '') return
    const key = String(raw)
    if (key === wardCode.value) return
    if (wardLocked.value) {
      setFeedback('info', '顶栏已固定到病区，模块不可另选')
      return
    }
    const bed = availableWards.value.find((w) => w.code === key || w.id === key)
    if (!bed) {
      setFeedback('warning', '病区不在当前科室范围内')
      return
    }
    moduleWardCode.value = bed.code
  }

  return {
    wards,
    loading,
    feedback,
    switching,
    wardCode,
    wardName,
    wardLocked,
    wardMatchKeys,
    currentWard,
    topIsDept,
    topIsWard,
    currentScope,
    availableWards,
    cascaderOptions,
    loadWards,
    setWardByCode,
  }
}
