import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useDialog } from 'naive-ui'
import type { SelectOption } from 'naive-ui'
import {
  addRiskMeasure,
  appendRiskTplMeasure,
  cancelRiskCase,
  cancelRiskClinicalMeasure,
  clearRiskCase,
  deleteRiskMeasure,
  getRiskCase,
  listRiskTplItems,
  type QcRiskCase,
  type QcRiskClinicalMeasure,
  type QcRiskMeasure,
  type QcRiskTplItem,
} from '../api/risk'
import { ApiError } from '../api/http'
import { listRiskAssigneeRoles, listUserLookups } from '../api/lookup'
import { buildAssigneeOptions } from '../utils/assigneeOptions'
import { formatYmd } from '../utils/date'
import { formatTime } from '../utils/format'
import { useQcRealtimeReload } from './useQcRealtimeBridge'
import { qcWorkStatusText } from '../utils/qcWorkStatus'
import { createUiNotice } from '../utils/uiNotice'
import {
  RISK_MEASURE_FILTER_OPTIONS,
  clinicalMeasureMatches,
  ledgerMeasureMatches,
  type RiskMeasureFilter,
} from '../utils/riskMeasureFilter'

export const EVIDENCE_PART_OPTIONS = [
  { label: '说明', value: 'note' },
  { label: '拍照', value: 'photo' },
  { label: '视频', value: 'video' },
  { label: '附件', value: 'file' },
]

/**
 * 高危个案详情：措施追加/删除、转归、SSE 重拉（无打分草稿）。
 */
export function useRiskDetail() {
  const route = useRoute()
  const router = useRouter()
  const message = createUiNotice()
  const dialog = useDialog()

  const loading = ref(false)
  const detail = ref<QcRiskCase | null>(null)
  const userOptions = ref<SelectOption[]>([])
  /** QC.RISK_ASSIGNEE_ROLES；空=不按角色限制 */
  const riskAssigneeRoles = ref<string[]>([])
  const tplItems = ref<QcRiskTplItem[]>([])

  const measureShow = ref(false)
  const saving = ref(false)
  /** tpl = 从护理模板追加；custom = 自定义一次性 */
  const addMode = ref<'tpl' | 'custom'>('tpl')

  const measureForm = reactive({
    content: '',
    ownerEmpNo: null as string | null,
    dueDate: null as number | null,
    tplKey: null as string | null,
    /** 自定义措施可选证据：勾选任一项即生成一份证据要求 */
    evidenceName: '完成证据',
    evidenceParts: [] as string[],
  })

  const selectedTplHasEvidence = computed(() => {
    const key = measureForm.tplKey?.trim() || ''
    const sep = key.indexOf('::')
    if (sep <= 0) return false
    const tpl = key.slice(0, sep)
    const item = key.slice(sep + 2)
    return !!tplItems.value.find(
      (it) => it.tplCode === tpl && it.itemCode === item && it.hasEvidence,
    )
  })
  const clearShow = ref(false)
  const clearForm = reactive({
    clearReason: 'MANUAL',
    clearNote: '',
  })

  const caseId = computed(() => Number(route.params.id))

  const tplOptions = computed<SelectOption[]>(() =>
    tplItems.value.map((it) => {
      const base = `${it.itemName}${it.freq ? `（${it.freq}）` : ''}${it.oneShot ? ' · 一次性' : ' · 开护理计划'}`
      const reason = (it.blockReason || (it.alreadyOpen ? '已开立' : '')).trim()
      return {
        label: reason ? `${base}(${reason})` : base,
        value: `${it.tplCode}::${it.itemCode}`,
        oneShot: it.oneShot,
        disabled: !!reason,
      }
    }),
  )

  function statusType(status: string): 'warning' | 'success' | 'default' {
    if (status === 'ACTIVE') return 'warning'
    if (status === 'CLEARED') return 'success'
    return 'default'
  }

  function levelType(level: string): 'error' | 'warning' | 'default' {
    if (level === 'HIGH') return 'error'
    if (level === 'MEDIUM') return 'warning'
    return 'default'
  }

  function patientLabel(d: QcRiskCase): string {
    const bed = d.bedNo ? `${d.bedNo}床 ` : ''
    return `${bed}${d.patientName || '—'}`
  }

  function measureMeta(m: QcRiskMeasure): string {
    const hasEv = (m.evidenceForms?.length ?? 0) > 0
    const parts = [
      m.sourceLabel || m.source || null,
      m.freq || null,
      m.ownerName || m.ownerEmpNo || null,
      m.dueDate ? `完成日 ${m.dueDate}` : null,
      hasEv ? '须交证' : null,
    ].filter(Boolean)
    return parts.join(' · ') || '—'
  }

  /** 措施结论码 → 文案（-1 待完成 / 1 已完成 / 2 已取消）；后端 statusLabel 优先。 */
  function measureStatusLabel(m: QcRiskMeasure): string {
    const label = (m.statusLabel || '').trim()
    if (label && !/^[A-Z][A-Z0-9_]*$/.test(label)) return label
    return qcWorkStatusText(m.status, '待完成')
  }

  async function loadAssigneeRoles() {
    try {
      riskAssigneeRoles.value = await listRiskAssigneeRoles()
    } catch {
      riskAssigneeRoles.value = []
    }
  }

  async function loadUsers(wardCode?: string | null, keepEmpNo?: string | null) {
    try {
      const users = await listUserLookups(wardCode)
      const opts = buildAssigneeOptions(users, riskAssigneeRoles.value, {
        keepEmpNo: keepEmpNo ?? detail.value?.ownerEmpNo,
        labelStyle: 'nameRoleEmp',
      })
      userOptions.value = opts
      if (riskAssigneeRoles.value.length > 0 && users.length > 0 && opts.length === 0) {
        message.warning('本病区职工未能匹配责任人角色配置，请检查 QC.RISK_ASSIGNEE_ROLES')
      }
    } catch {
      userOptions.value = []
    }
  }

  let loadSeq = 0
  async function load() {
    const id = caseId.value
    if (!id) return
    const seq = ++loadSeq
    loading.value = true
    try {
      const d = await getRiskCase(id)
      if (seq !== loadSeq) return // 过期响应丢弃，防快速切换串单
      detail.value = d
      await loadUsers(d.wardCode)
    } catch (e) {
      if (seq !== loadSeq) return
      message.error(e instanceof Error ? e.message : '加载失败')
    } finally {
      if (seq === loadSeq) loading.value = false
    }
  }

  // 同路由仅参数变化（前进/后退于两个个案）组件复用时重灌，防停留旧个案
  watch(caseId, (n, o) => {
    if (n && n !== o) {
      detail.value = null
      void load()
    }
  })

  function onVis() {
    if (document.visibilityState === 'visible') void load()
  }
  onMounted(() => {
    void loadAssigneeRoles().then(() => load())
    document.addEventListener('visibilitychange', onVis)
  })
  onUnmounted(() => {
    document.removeEventListener('visibilitychange', onVis)
  })

  useQcRealtimeReload(
    ['RISK_CHANGED'],
    () => load(),
    (e) => e.caseId == null || e.caseId === caseId.value,
  )

  const isActive = computed(() => detail.value?.status === 'ACTIVE')
  const openMeasureCount = computed(() => detail.value?.openMeasureCount ?? 0)
  const canClear = computed(() => isActive.value && openMeasureCount.value === 0)
  const measureFilter = ref<RiskMeasureFilter>('default')
  const measures = computed(() =>
    (detail.value?.measures ?? []).filter((m) => ledgerMeasureMatches(m, measureFilter.value)),
  )
  const clinicalMeasures = computed(() =>
    (detail.value?.clinicalMeasures ?? []).filter((m) =>
      clinicalMeasureMatches(m, measureFilter.value),
    ),
  )

  function clinicalMeta(m: QcRiskClinicalMeasure): string {
    const parts = [
      m.originLabel,
      m.freq || null,
      m.tplName || m.tplCode || null,
      m.startTime ? `开立 ${formatTime(m.startTime)}` : null,
    ].filter(Boolean)
    return parts.join(' · ') || '—'
  }

  function onCancelClinical(m: QcRiskClinicalMeasure) {
    dialog.warning({
      title: '取消临床措施',
      content: `确认取消「${m.itemName}」？将停止该项并取消未完成护理任务。`,
      positiveText: '取消措施',
      negativeText: '返回',
      onPositiveClick: async () => {
        try {
          await cancelRiskClinicalMeasure(caseId.value, m.itemId)
          message.success('已取消')
          await load()
        } catch (e) {
          message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '取消失败')
        }
      },
    })
  }

  async function openAddMeasure() {
    addMode.value = 'tpl'
    measureForm.content = ''
    measureForm.ownerEmpNo = detail.value?.ownerEmpNo ?? null
    measureForm.dueDate = null
    measureForm.tplKey = null
    measureForm.evidenceName = '完成证据'
    measureForm.evidenceParts = []
    measureShow.value = true
    try {
      tplItems.value = await listRiskTplItems(caseId.value)
      if (tplItems.value.length === 0) addMode.value = 'custom'
    } catch {
      tplItems.value = []
      addMode.value = 'custom'
    }
  }

  async function onAddMeasure() {
    const owner = userOptions.value.find((o) => o.value === measureForm.ownerEmpNo) as
      | (SelectOption & { name?: string })
      | undefined
    saving.value = true
    try {
      if (addMode.value === 'tpl') {
        const key = measureForm.tplKey?.trim() || ''
        const sep = key.indexOf('::')
        if (sep <= 0) {
          message.warning('请选择护理措施')
          return
        }
        const result = await appendRiskTplMeasure(caseId.value, {
          tplCode: key.slice(0, sep),
          itemCode: key.slice(sep + 2),
          ownerEmpNo: measureForm.ownerEmpNo,
          ownerName: owner?.name ?? null,
        })
        message.success(result.message || '已追加')
      } else {
        const content = measureForm.content.trim()
        if (!content) {
          message.warning('请填写措施')
          return
        }
        const due = measureForm.dueDate != null ? formatYmd(measureForm.dueDate) : null
        const parts = new Set(measureForm.evidenceParts)
        const evidenceReqs =
          parts.size === 0
            ? []
            : [
                {
                  name: measureForm.evidenceName.trim() || '完成证据',
                  requireNote: parts.has('note'),
                  requirePhoto: parts.has('photo'),
                  requireVideo: parts.has('video'),
                  requireFile: parts.has('file'),
                },
              ]
        await addRiskMeasure(caseId.value, {
          content,
          ownerEmpNo: measureForm.ownerEmpNo,
          ownerName: owner?.name ?? null,
          dueDate: due,
          evidenceReqs,
        })
        message.success('自定义措施已添加并推送护理任务')
      }
      measureShow.value = false
      await load()
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '添加失败')
    } finally {
      saving.value = false
    }
  }

  function onDeleteMeasure(row: QcRiskMeasure) {
    dialog.warning({
      title: '删除措施',
      content: '将取消对应护理任务，确认删除？',
      positiveText: '删除',
      negativeText: '取消',
      onPositiveClick: async () => {
        try {
          await deleteRiskMeasure(caseId.value, row.id)
          message.success('已删除')
          await load()
        } catch (e) {
          message.error(e instanceof Error ? e.message : '删除失败')
        }
      },
    })
  }

  function openClear() {
    clearForm.clearReason = 'MANUAL'
    clearForm.clearNote = ''
    clearShow.value = true
  }

  async function onClear() {
    saving.value = true
    try {
      await clearRiskCase(caseId.value, {
        clearReason: clearForm.clearReason,
        clearNote: clearForm.clearNote.trim() || null,
      })
      message.success('已转归')
      clearShow.value = false
      await load()
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '转归失败')
    } finally {
      saving.value = false
    }
  }

  function onCancel() {
    dialog.warning({
      title: '取消个案',
      content: '取消后不可恢复，确认？',
      positiveText: '取消个案',
      negativeText: '返回',
      onPositiveClick: async () => {
        try {
          await cancelRiskCase(caseId.value)
          message.success('已取消')
          await load()
        } catch (e) {
          message.error(e instanceof Error ? e.message : '操作失败')
        }
      },
    })
  }

  return {
    router,
    uiNotice: message,
    loading,
    saving,
    detail,
    userOptions,
    tplItems,
    measureShow,
    addMode,
    measureForm,
    selectedTplHasEvidence,
    clearShow,
    clearForm,
    tplOptions,
    isActive,
    openMeasureCount,
    canClear,
    measureFilter,
    measureFilterOptions: RISK_MEASURE_FILTER_OPTIONS,
    measures,
    clinicalMeasures,
    EVIDENCE_PART_OPTIONS,
    statusType,
    levelType,
    formatTime,
    patientLabel,
    measureMeta,
    measureStatusLabel,
    clinicalMeta,
    onCancelClinical,
    openAddMeasure,
    onAddMeasure,
    onDeleteMeasure,
    openClear,
    onClear,
    onCancel,
  }
}
