/**
 * 质量指标页：列表加载、生成核算、详情确认/重开、手工调整、目标阈值。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useDialog, useMessage, type SelectOption } from 'naive-ui'
import {
  adjustKpiValue,
  confirmKpiPeriod,
  ensureKpiPeriod,
  getKpiPeriod,
  listKpiIndicators,
  listKpiPeriods,
  listKpiTargets,
  recalcKpiPeriod,
  reopenKpiPeriod,
  upsertKpiTarget,
  type QcKpiIndicator,
  type QcKpiPeriod,
  type QcKpiPeriodType,
  type QcKpiTarget,
  type QcKpiValue,
} from '../../api/kpi'
import { ApiError } from '../../api/http'
import { listDeptLookups, type DeptLookup } from '../../api/lookup'
import { useQcRealtimeReload } from '../../composables/useQcRealtimeBridge'
import { createTablePagination, resetTablePage } from '../../utils/tablePagination'
import {
  buildPeriodKeyOptions,
  currentYm,
  defaultKeyForType,
  keyFormatHint,
  keyPattern,
  periodTypeOptions,
} from './periodKeys'
import {
  buildFormulaColumns,
  buildPeriodColumns,
  buildTargetColumns,
  buildValueColumns,
} from './kpiColumns'

export function useKpiPage() {
  const message = useMessage()
  const dialog = useDialog()

  const tab = ref<'periods' | 'targets' | 'formulas'>('periods')
  const loading = ref(false)
  const periods = ref<QcKpiPeriod[]>([])
  const targets = ref<QcKpiTarget[]>([])
  const indicators = ref<QcKpiIndicator[]>([])
  const formulaRows = ref<QcKpiIndicator[]>([])
  const wardOptions = ref<SelectOption[]>([])
  const periodPagination = createTablePagination(20)
  const targetPagination = createTablePagination(20)
  const formulaPagination = createTablePagination(20)
  const valuePagination = createTablePagination(20)

  const filterType = ref<QcKpiPeriodType | null>(null)
  const filterKey = ref<string | null>(null)
  const ensureShow = ref(false)
  const ensuring = ref(false)
  const ensureForm = reactive({
    periodType: 'MONTH' as QcKpiPeriodType,
    periodKey: currentYm(),
    wardCode: null as string | null,
    indicatorCodes: [] as string[],
  })

  const detailShow = ref(false)
  const detail = ref<QcKpiPeriod | null>(null)
  const detailLoading = ref(false)

  const adjustShow = ref(false)
  const adjusting = ref(false)
  const adjustForm = reactive({
    indicatorCode: '',
    indicatorName: '',
    numerator: 0 as number,
    denominator: 0 as number,
    note: '',
  })

  const targetShow = ref(false)
  const targetSaving = ref(false)
  const targetForm = reactive({
    indicatorCode: '',
    wardCode: null as string | null,
    targetValue: 0 as number,
    remark: '',
  })

  async function loadDepts() {
    try {
      const depts = await listDeptLookups()
      wardOptions.value = depts
        .filter((d: DeptLookup) => d.type === 'WARD')
        .map((d) => ({ label: `${d.name}（${d.code}）`, value: d.code }))
    } catch {
      wardOptions.value = []
    }
  }

  async function loadPeriods() {
    loading.value = true
    try {
      periods.value = await listKpiPeriods({
        periodType: filterType.value,
        periodKey: filterKey.value,
      })
      resetTablePage(periodPagination)
    } catch (e) {
      message.error(e instanceof Error ? e.message : '加载失败')
    } finally {
      loading.value = false
    }
  }

  async function loadEnabledIndicators() {
    try {
      indicators.value = await listKpiIndicators(false)
    } catch {
      indicators.value = []
    }
  }

  async function loadTargets() {
    loading.value = true
    try {
      targets.value = await listKpiTargets()
      resetTablePage(targetPagination)
    } catch (e) {
      message.error(e instanceof Error ? e.message : '加载目标失败')
    } finally {
      loading.value = false
    }
  }

  async function loadFormulas() {
    loading.value = true
    try {
      formulaRows.value = await listKpiIndicators(true)
      resetTablePage(formulaPagination)
    } catch (e) {
      message.error(e instanceof Error ? e.message : '加载公式失败')
    } finally {
      loading.value = false
    }
  }

  async function setTab(name: 'periods' | 'targets' | 'formulas') {
    if (tab.value === name) return
    tab.value = name
    if (name === 'periods') await loadPeriods()
    else if (name === 'targets') await loadTargets()
    else await loadFormulas()
  }

  onMounted(async () => {
    await loadDepts()
    await loadEnabledIndicators()
    await loadPeriods()
  })

  useQcRealtimeReload(['KPI_CHANGED'], async () => {
    if (tab.value === 'periods') await loadPeriods()
    else if (tab.value === 'targets') await loadTargets()
    else await loadFormulas()
  })

  function openEnsure() {
    const type = (filterType.value || 'MONTH') as QcKpiPeriodType
    ensureForm.periodType = type
    ensureForm.periodKey = filterKey.value?.trim() || defaultKeyForType(type)
    ensureForm.wardCode = null
    ensureForm.indicatorCodes = indicators.value.map((i) => i.code)
    ensureShow.value = true
  }

  function onEnsureTypeChange(type: QcKpiPeriodType) {
    ensureForm.periodType = type
    ensureForm.periodKey = defaultKeyForType(type)
  }

  async function onEnsure() {
    const type = ensureForm.periodType
    const key = ensureForm.periodKey.trim()
    const ward = ensureForm.wardCode?.trim()
    if (!keyPattern(type).test(key)) {
      message.warning(keyFormatHint(type))
      return
    }
    if (!ward) {
      message.warning('请选择病区')
      return
    }
    if (!ensureForm.indicatorCodes.length) {
      message.warning('请至少选择一个指标')
      return
    }
    ensuring.value = true
    try {
      const id = await ensureKpiPeriod({
        periodType: type,
        periodKey: key,
        wardCode: ward,
        indicatorCodes: [...ensureForm.indicatorCodes],
      })
      message.success('已生成并核算')
      ensureShow.value = false
      filterType.value = type
      filterKey.value = key
      await loadPeriods()
      await openDetail(id)
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '失败')
    } finally {
      ensuring.value = false
    }
  }

  async function openDetail(id: number) {
    detailShow.value = true
    detailLoading.value = true
    try {
      detail.value = await getKpiPeriod(id)
      resetTablePage(valuePagination)
    } catch (e) {
      message.error(e instanceof Error ? e.message : '加载详情失败')
      detailShow.value = false
    } finally {
      detailLoading.value = false
    }
  }

  async function onRecalc() {
    const cur = detail.value
    if (!cur) return
    try {
      await recalcKpiPeriod(cur.id)
      message.success('已重新核算')
      detail.value = await getKpiPeriod(cur.id)
      await loadPeriods()
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '核算失败')
    }
  }

  function onConfirm() {
    const cur = detail.value
    if (!cur) return
    dialog.warning({
      title: '确认发布？',
      content: '确认后护理端可见超标关注；草稿方可再改需先重开。',
      positiveText: '确认',
      negativeText: '取消',
      onPositiveClick: async () => {
        try {
          await confirmKpiPeriod(cur.id)
          message.success('已确认发布')
          detail.value = await getKpiPeriod(cur.id)
          await loadPeriods()
        } catch (e) {
          message.error(
            e instanceof ApiError ? e.message : e instanceof Error ? e.message : '确认失败',
          )
        }
      },
    })
  }

  function onReopen() {
    const cur = detail.value
    if (!cur) return
    dialog.warning({
      title: '重开为草稿？',
      content: '护理端超标关注将按重开后状态不再展示本周期已确认结果，直至再次确认。',
      positiveText: '重开',
      negativeText: '取消',
      onPositiveClick: async () => {
        try {
          await reopenKpiPeriod(cur.id)
          message.success('已重开')
          detail.value = await getKpiPeriod(cur.id)
          await loadPeriods()
        } catch (e) {
          message.error(
            e instanceof ApiError ? e.message : e instanceof Error ? e.message : '重开失败',
          )
        }
      },
    })
  }

  function openAdjust(v: QcKpiValue) {
    adjustForm.indicatorCode = v.indicatorCode
    adjustForm.indicatorName = v.indicatorName
    adjustForm.numerator = Number(v.numerator)
    adjustForm.denominator = Number(v.denominator)
    adjustForm.note = v.note || ''
    adjustShow.value = true
  }

  async function onAdjust() {
    const cur = detail.value
    if (!cur) return
    adjusting.value = true
    try {
      await adjustKpiValue(cur.id, adjustForm.indicatorCode, {
        numerator: adjustForm.numerator,
        denominator: adjustForm.denominator,
        note: adjustForm.note.trim() || null,
      })
      message.success('已调整')
      adjustShow.value = false
      detail.value = await getKpiPeriod(cur.id)
      await loadPeriods()
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '调整失败')
    } finally {
      adjusting.value = false
    }
  }

  async function openTarget(row?: QcKpiTarget) {
    if (!indicators.value.length) {
      try {
        indicators.value = await listKpiIndicators(false)
      } catch {
        /* 目标下拉可退回内置五项 */
      }
    }
    targetForm.indicatorCode = row?.indicatorCode || indicators.value[0]?.code || 'NQI_07A'
    targetForm.wardCode = row?.wardCode ?? null
    targetForm.targetValue = row ? Number(row.targetValue) : 0
    targetForm.remark = row?.remark || ''
    targetShow.value = true
  }

  async function onSaveTarget() {
    if (!targetForm.indicatorCode.trim()) {
      message.warning('请填写指标码')
      return
    }
    targetSaving.value = true
    try {
      await upsertKpiTarget({
        indicatorCode: targetForm.indicatorCode.trim(),
        wardCode: targetForm.wardCode,
        targetValue: targetForm.targetValue,
        remark: targetForm.remark.trim() || null,
      })
      message.success('目标已保存')
      targetShow.value = false
      await loadTargets()
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '保存失败')
    } finally {
      targetSaving.value = false
    }
  }

  const periodColumns = computed(() => buildPeriodColumns({ openDetail }))
  const valueColumns = computed(() => buildValueColumns({ detail, openAdjust }))
  const targetColumns = computed(() => buildTargetColumns({ openTarget }))
  const formulaColumns = computed(() => buildFormulaColumns())

  const indicatorOptions = computed<SelectOption[]>(() =>
    indicators.value.length
      ? indicators.value.map((f) => ({ label: `${f.label} ${f.code}`, value: f.code }))
      : [
          { label: '跌倒发生率 NQI_07A', value: 'NQI_07A' },
          { label: '院内压疮发生率 NQI_08', value: 'NQI_08' },
          { label: '身体约束率 NQI_06', value: 'NQI_06' },
          { label: '非计划拔管率 NQI_09', value: 'NQI_09' },
          { label: '不良事件件数 NQI_AE', value: 'NQI_AE' },
        ],
  )

  const periodKeyOptions = computed(() => buildPeriodKeyOptions(ensureForm.periodType))
  const filterKeyOptions = computed(() =>
    filterType.value ? buildPeriodKeyOptions(filterType.value) : [],
  )

  function onFilterTypeChange(v: QcKpiPeriodType | null) {
    filterKey.value = null
    if (v) filterKey.value = defaultKeyForType(v)
    void loadPeriods()
  }

  return {
    tab,
    loading,
    periods,
    targets,
    indicators,
    formulaRows,
    wardOptions,
    periodPagination,
    targetPagination,
    formulaPagination,
    valuePagination,
    filterType,
    filterKey,
    ensureShow,
    ensuring,
    ensureForm,
    detailShow,
    detail,
    detailLoading,
    adjustShow,
    adjusting,
    adjustForm,
    targetShow,
    targetSaving,
    targetForm,
    periodTypeOptions,
    periodKeyOptions,
    filterKeyOptions,
    indicatorOptions,
    periodColumns,
    valueColumns,
    targetColumns,
    formulaColumns,
    setTab,
    loadPeriods,
    loadTargets,
    loadFormulas,
    openEnsure,
    onEnsureTypeChange,
    onEnsure,
    onRecalc,
    onConfirm,
    onReopen,
    onAdjust,
    openTarget,
    onSaveTarget,
    onFilterTypeChange,
  }
}
