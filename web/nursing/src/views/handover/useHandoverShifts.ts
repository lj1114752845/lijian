/**
 * 交班「班次与模板」（业务：今天有哪些班、这一班用哪套模板/字段）。
 * 模板来源优先本病区，其次全院默认；建议日期/班型由后端解析结果给出。
 */
import { computed, ref, type Ref } from 'vue'
import { useMessage } from 'naive-ui'
import { ApiError } from '../../api/http'
import { listHandShifts, resolveHandShiftTemplates } from '../../api/handover'
import type { HandShiftDetail, HandShiftSummary, HandShiftTpl } from '../../types/handover'
import { shiftTypeLabel } from '../../types/handover'

export interface HandoverShiftsDeps {
  wardCode: Ref<string>
  /** 页面级 loading（列表与详情共用） */
  loading: Ref<boolean>
  detail: Ref<HandShiftDetail | null>
  selectedPatientId: Ref<number | null>
  /** 当前班次不在列表里时清空关联状态 */
  onShiftCleared?: () => void
}

/** 业务日：本地时区 yyyy-MM-dd */
function formatToday(): string {
  const d = new Date()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${d.getFullYear()}-${m}-${day}`
}

export function useHandoverShifts(deps: HandoverShiftsDeps) {
  const message = useMessage()

  const shiftDate = ref(formatToday())
  const shiftType = ref('')
  const templates = ref<HandShiftTpl[]>([])
  const tplSource = ref<'GLOBAL' | 'WARD' | string>('GLOBAL')
  const shifts = ref<HandShiftSummary[]>([])

  const shiftTypeOptions = computed(() =>
    templates.value.map((t) => ({
      label: `${t.name}（${t.startTime}-${t.endTime}）`,
      value: t.code,
    })),
  )

  const tplNameMap = computed(() => {
    const m: Record<string, string> = { ...shiftTypeLabel }
    for (const t of templates.value) m[t.code] = t.name
    return m
  })

  const sourceHint = computed(() =>
    tplSource.value === 'WARD' ? '本病区班次' : '全院默认班次',
  )

  function shiftDisplayName(s: HandShiftSummary): string {
    return s.shiftTypeName || tplNameMap.value[s.shiftType] || s.shiftType
  }

  async function loadTemplates(applySuggest = true) {
    if (!deps.wardCode.value) {
      templates.value = []
      return
    }
    try {
      const resolved = await resolveHandShiftTemplates(deps.wardCode.value)
      templates.value = resolved.templates
      tplSource.value = resolved.source
      if (applySuggest) {
        if (resolved.suggestedShiftDate) shiftDate.value = resolved.suggestedShiftDate
        if (resolved.suggestedCode) {
          shiftType.value = resolved.suggestedCode
        } else if (templates.value.length) {
          shiftType.value = templates.value[0].code
        } else {
          shiftType.value = ''
        }
      } else if (shiftType.value && !templates.value.some((t) => t.code === shiftType.value)) {
        shiftType.value = templates.value[0]?.code ?? ''
      }
    } catch (e) {
      templates.value = []
      message.error(e instanceof ApiError ? e.message : '加载班次模板失败')
    }
  }

  async function loadShifts() {
    if (!deps.wardCode.value || !shiftDate.value) {
      shifts.value = []
      return
    }
    deps.loading.value = true
    try {
      shifts.value = await listHandShifts(deps.wardCode.value, shiftDate.value)
      if (
        deps.detail.value &&
        !shifts.value.some((s) => s.id === deps.detail.value?.shift.id)
      ) {
        deps.detail.value = null
        deps.selectedPatientId.value = null
        deps.onShiftCleared?.()
      }
    } catch (e) {
      shifts.value = []
      message.error(e instanceof ApiError ? e.message : '加载交班列表失败')
    } finally {
      deps.loading.value = false
    }
  }

  return {
    shiftDate,
    shiftType,
    templates,
    tplSource,
    shifts,
    shiftTypeOptions,
    tplNameMap,
    sourceHint,
    shiftDisplayName,
    loadTemplates,
    loadShifts,
  }
}
