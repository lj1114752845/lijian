/**
 * 日项目业务（业务：按平台配置的日项目目录录入）：
 * 目录加载、字段读写（数值/文本/备注）、绝对值域（metricBound）、出入量汇总与过敏史回填。
 * 体征项（CHART/EXTRA）的启停判定也在这里，因为侧栏渲染与保存校验共用同一口径。
 */
import { computed, ref, type Ref } from 'vue'
import { useMessage } from 'naive-ui'
import {
  fetchAllergySuggest,
  fetchVitalDayItems,
  fetchVitalSignItems,
  type VitalDayItem,
  type VitalSignItem,
} from '../../api/vitals'
import { dayChartKey, findDayItemByChartKey } from './dayItemHelpers'
import { numOrNull } from './useVitalDraft'
import type { IoSum } from './useIoPull'

export interface VitalDayItemsDeps {
  cureNo: Ref<string>
  /** 日项目目录（启停/顺序/数据源） */
  dayItems: Ref<VitalDayItem[]>
  /** 体征项目录（CHART 上画布 / EXTRA 侧栏附加项） */
  signItems: Ref<VitalSignItem[]>
  dayForm: Ref<{ values: Record<string, string>; value1: Record<string, string> }>
  /** 日项目当前是否可编辑（编辑窗口判定在 useVitalSave，用 getter 避免循环依赖） */
  canEditDay: () => boolean
}

export function useVitalDayItems(deps: VitalDayItemsDeps) {
  const message = useMessage()
  const pullingAllergy = ref(false)

  const chartEnabledCodes = computed(() => {
    const set = new Set<string>()
    for (const item of deps.signItems.value) {
      if (String(item.kind).toUpperCase() === 'CHART') set.add(item.code.toLowerCase())
    }
    return set
  })
  const extraItems = computed(() =>
    deps.signItems.value.filter((i) => String(i.kind).toUpperCase() === 'EXTRA'),
  )
  function chartEnabled(code: string): boolean {
    if (!deps.signItems.value.length) return true
    return chartEnabledCodes.value.has(code.toLowerCase())
  }

  const showIoPull = computed(() =>
    deps.dayItems.value.some((i) => String(i.source).toUpperCase() === 'IO_SHEET'),
  )
  const showAllergyPull = computed(() =>
    deps.dayItems.value.some((i) => String(i.source).toUpperCase() === 'ALLERGY'),
  )

  function setDayValue(code: string, value: string) {
    deps.dayForm.value.values = { ...deps.dayForm.value.values, [code]: value }
  }

  function setDayValue1(code: string, value: string) {
    deps.dayForm.value.value1 = { ...deps.dayForm.value.value1, [code]: value }
  }

  function setDayNumber(code: string, value: number | null) {
    setDayValue(code, value == null ? '' : String(value))
  }

  function dayNumberOf(code: string): number | null {
    return numOrNull(deps.dayForm.value.values[code])
  }

  /** 出入量汇总写入日项目草稿（按 chartKey 定位，未配置项跳过） */
  function applyIoSumToDayForm(sum: IoSum) {
    const put = (chartKey: string, text: string) => {
      const item = findDayItemByChartKey(deps.dayItems.value, chartKey)
      if (!item) return
      setDayValue(item.code, text)
    }
    if (sum.intakeMl != null) put('intake', String(sum.intakeMl))
    if (sum.outputMl != null) put('output', String(sum.outputMl))
    if (sum.urineMl != null) put('urine', String(sum.urineMl))
    if (sum.drainageMl != null) put('drainage', String(sum.drainageMl))
    const stool = (sum.stool || '').trim()
    if (stool) put('stool', stool)
  }

  /** 侧栏录入绝对值域：优先体征/日项目配置；未配则不限。 */
  function metricBound(code: string): { min?: number; max?: number } {
    const key = code.toLowerCase()
    const sign = deps.signItems.value.find((i) => i.code.toLowerCase() === key)
    if (sign) {
      return {
        min: sign.valueMin != null ? Number(sign.valueMin) : undefined,
        max: sign.valueMax != null ? Number(sign.valueMax) : undefined,
      }
    }
    const day =
      deps.dayItems.value.find((i) => i.code.toLowerCase() === key) ||
      deps.dayItems.value.find((i) => dayChartKey(i) === key)
    if (day) {
      return {
        min: day.valueMin != null ? Number(day.valueMin) : undefined,
        max: day.valueMax != null ? Number(day.valueMax) : undefined,
      }
    }
    return {}
  }

  async function loadDayItems() {
    try {
      deps.dayItems.value = await fetchVitalDayItems()
    } catch (e) {
      deps.dayItems.value = []
      message.error(e instanceof Error ? e.message : '加载日项目目录失败')
    }
    try {
      deps.signItems.value = await fetchVitalSignItems()
    } catch (e) {
      deps.signItems.value = []
      message.error(e instanceof Error ? e.message : '加载体征项目录失败')
    }
  }

  async function pullAllergySuggest() {
    if (!deps.cureNo.value || !deps.canEditDay()) return
    pullingAllergy.value = true
    try {
      const res = await fetchAllergySuggest(deps.cureNo.value)
      const text = (res.allergyDrugs || '').trim()
      if (!text) {
        message.info('暂无过敏史可填入')
        return
      }
      const targets = deps.dayItems.value.filter((i) => String(i.source).toUpperCase() === 'ALLERGY')
      if (!targets.length) {
        message.warning('未配置过敏数据源日项目')
        return
      }
      for (const item of targets) setDayValue(item.code, text)
      message.success('已填入过敏史，请保存')
    } catch (e) {
      message.error(e instanceof Error ? e.message : '拉取过敏史失败')
    } finally {
      pullingAllergy.value = false
    }
  }

  return {
    pullingAllergy,
    extraItems,
    chartEnabled,
    showIoPull,
    showAllergyPull,
    setDayValue,
    setDayValue1,
    setDayNumber,
    dayNumberOf,
    applyIoSumToDayForm,
    metricBound,
    loadDayItems,
    pullAllergySuggest,
  }
}
