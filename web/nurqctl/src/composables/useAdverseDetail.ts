import { computed, h, onErrorCaptured, onMounted, reactive, ref, shallowRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { NInput, useDialog } from 'naive-ui'
import type { SelectOption } from 'naive-ui'
import type { RecordData, SheetConfigData } from '@sheet/core'
import { fillPlaceholders } from '@sheet/core'
import { buildSourceSheetParams } from '../sheet/sourceSheetParams'
import { listUserLookups } from '../api/lookup'
import {
  FOLLOWUP_OPTIONS,
  addAdverseAction,
  closeAdverseEvent,
  deleteAdverseAction,
  emptyFishbone,
  fishboneToRootCauseText,
  getAdverseFishboneConfig,
  followupAdverseAction,
  getAdverseEvent,
  getAdverseSourceSheet,
  getAdverseSourceSheetPreview,
  returnAdverseEvent,
  saveAdverseRca,
  startAnalysisAdverseEvent,
  type AdverseAction,
  type AdverseEvent,
  type AdverseFishbone,
  type AdverseFishboneCategory,
  type AdverseSourceSheet,
} from '../api/adverse'
import { ApiError } from '../api/http'
import { injectSession } from './useSession'
import { hasPermission } from '../data/menus'
import { normalizeCeDocument } from '../sheet/ceDocument'
import { createQcPreviewHost } from '../sheet/previewHost'
import { buildAssigneeOptions } from '../utils/assigneeOptions'
import { adverseEventStatusType } from '../utils/adverseEventStatus'
import { formatTime } from '../utils/format'
import { createUiNotice } from '../utils/uiNotice'
import { useQcRealtimeReload } from './useQcRealtimeBridge'
import { QC_WORK_STATUS } from '../utils/qcWorkStatus'

export const TEMP_PART_OPTIONS = [
  { label: '说明', value: 'note' },
  { label: '拍照', value: 'photo' },
  { label: '视频', value: 'video' },
  { label: '附件', value: 'file' },
]

export const ADVERSE_STEPS = [
  { key: 'SUBMITTED', label: '待处理' },
  { key: 'ANALYZING', label: '分析' },
  { key: 'IMPROVING', label: '整改' },
  { key: 'CLOSED', label: '结案' },
]

export type ActionSubLine = {
  key: string
  label: string
  kind: 'evidence'
  formKey?: string
  status?: number
  /** 有填写内容可查看 */
  canView: boolean
}

/**
 * 不良事件详情：RCA 草稿 keepLocal、措施子项、源文书预览、SSE。
 */
export function useAdverseDetail() {
  const route = useRoute()
  const router = useRouter()
  const message = createUiNotice()
  const dialog = useDialog()
  const { session } = injectSession()

  const loading = ref(false)
  const saving = ref(false)
  const row = ref<AdverseEvent | null>(null)
  const returnShow = ref(false)
  const returnComment = ref('')
  const sourceShow = ref(false)
  const sourceLoading = ref(false)
  const source = ref<AdverseSourceSheet | null>(null)
  const sourceFormConfig = ref<SheetConfigData | null>(null)
  const sourceFormDocument = shallowRef<unknown>({ main: [] })
  const sourceFormRecord = ref<RecordData | null>(null)
  const sourceFormKey = ref(0)
  const sourceFormError = ref('')
  const sourceTitle = ref('源文书')
  const sourcePatientId = ref<string | null>(null)
  const sourceVisitId = ref<string | null>(null)
  const sourceUseCe = computed(() => !!sourceFormConfig.value)
  /** 源文书页眉 $Param：事件台账病人快照，供 {{PatientName}} 等展开与 preload 回填 */
  const sourceExternalParams = computed(() =>
    buildSourceSheetParams(row.value, sourceTitle.value, {
      code: session.value?.user.empNo,
      name: session.value?.user.name,
    }),
  )

  const sourceHost = createQcPreviewHost(
    (msg) =>
      new Promise((resolve) => {
        dialog.warning({
          title: '确认',
          content: msg,
          positiveText: '确定',
          negativeText: '取消',
          onPositiveClick: () => resolve(true),
          onNegativeClick: () => resolve(false),
          onClose: () => resolve(false),
        })
      }),
  )

  const rcaForm = reactive({
    reviewSummary: '',
    directCause: '',
    rootCause: '',
    responsibility: null as string | null,
    fishbone: emptyFishbone() as AdverseFishbone,
  })
  /** 首屏已灌过 RCA；之后分析中静默重拉可保留本地草稿 */
  const rcaHydrated = ref(false)
  const fishboneCategories = ref<AdverseFishboneCategory[]>([])
  const causePresets = ref<AdverseFishbone>(emptyFishbone())
  const actionPresets = ref<string[]>([])
  /** 责任人可见角色编码（配置顺序）；空=不限制 */
  const assigneeRoles = ref<string[]>([])
  const actionForm = reactive({
    content: '',
    ownerEmpNo: null as string | null,
    dueDate: null as string | null,
  })
  /** 与措施同一次提交的证据子措施草稿 */
  const pendingName = ref('')
  const pendingParts = ref<string[]>([])
  const pendingSubs = ref<
    Array<{
      key: string
      kind: 'evidence'
      name: string
      label: string
      parts?: string[]
    }>
  >([])
  const evidenceShow = ref(false)
  const evidenceTitle = ref('完成证据')
  const evidenceConfig = ref<SheetConfigData | null>(null)
  const evidenceRecord = ref<RecordData | null>(null)
  const evidenceKey = ref(0)
  const actionPresetOptions = computed(() => {
    const q = actionForm.content.trim()
    return actionPresets.value
      .filter((item) => !q || item.includes(q))
      .map((item) => ({ label: item, value: item }))
  })
  function showActionMenu(): boolean {
    return actionPresetOptions.value.length > 0
  }
  const userOptions = ref<SelectOption[]>([])

  const id = computed(() => Number(route.params.id))
  const canHandle = computed(() =>
    hasPermission(session.value?.user.permissions, 'qc:adverse:view', session.value?.user.reserved),
  )

  const steps = ADVERSE_STEPS

  const stepIndex = computed(() => {
    const st = row.value?.status
    if (st === 'RETURNED' || st === 'DRAFT') return -1
    const i = steps.findIndex((s) => s.key === st)
    return i
  })

  async function loadUsers(wardCode?: string | null) {
    try {
      const users = await listUserLookups(wardCode)
      userOptions.value = buildAssigneeOptions(users, assigneeRoles.value, {
        keepEmpNo: actionForm.ownerEmpNo,
        labelStyle: 'nameRoleEmp',
      })
      if (users.length > 0 && userOptions.value.length === 0) {
        message.warning('本病区职工未能匹配责任人角色配置，请检查 QC.ADVERSE_ASSIGNEE_ROLES')
      }
    } catch (e) {
      userOptions.value = []
      message.error(e instanceof Error ? e.message : '加载责任人失败')
    }
  }

  async function load(opts?: { keepLocalRca?: boolean }) {
    if (!Number.isFinite(id.value)) {
      message.error('无效的事件')
      return
    }
    loading.value = true
    try {
      const data = await getAdverseEvent(id.value)
      row.value = data
      // 分析中未定稿且已灌过一次：SSE/静默重拉保留本地 RCA，避免冲掉正在编辑的内容
      const editingRca =
        rcaHydrated.value && data.status === 'ANALYZING' && !data.rca?.finalized
      const keepRca = opts?.keepLocalRca ?? editingRca
      if (!keepRca) {
        const rca = data.rca
        rcaForm.reviewSummary = rca?.reviewSummary || ''
        rcaForm.directCause = rca?.directCause || ''
        rcaForm.rootCause = rca?.rootCause || ''
        rcaForm.responsibility = rca?.responsibility || null
        rcaForm.fishbone = {
          ...emptyFishbone(fishboneCategories.value.map((c) => c.code)),
          ...(rca?.fishbone || {}),
        }
        rcaHydrated.value = true
      }
      await loadUsers(data.wardCode)
    } catch (e) {
      message.error(e instanceof Error ? e.message : '加载失败')
    } finally {
      loading.value = false
    }
  }

  async function loadFishboneConfig() {
    try {
      const cfg = await getAdverseFishboneConfig()
      fishboneCategories.value = cfg.categories || []
      const codes = fishboneCategories.value.map((c) => c.code)
      causePresets.value = { ...emptyFishbone(codes), ...(cfg.presets || {}) }
      actionPresets.value = cfg.actionPresets || []
      assigneeRoles.value = (cfg.assigneeRoles || []).map((c) => c.trim()).filter(Boolean)
      rcaForm.fishbone = {
        ...emptyFishbone(codes),
        ...rcaForm.fishbone,
      }
    } catch {
      fishboneCategories.value = []
      causePresets.value = emptyFishbone()
      actionPresets.value = []
      assigneeRoles.value = []
    }
  }

  onMounted(() => {
    void loadFishboneConfig().then(() => void load({ keepLocalRca: false }))
  })

  watch(id, () => {
    rcaHydrated.value = false
    void load({ keepLocalRca: false })
  })

  // SSE：默认 keepLocalRca（分析中编辑 RCA）
  useQcRealtimeReload(
    ['ADVERSE_CHANGED'],
    () => load(),
    (e) => e.eventId == null || e.eventId === Number(route.params.id),
  )

  function resetSourcePreview() {
    source.value = null
    sourceFormConfig.value = null
    sourceFormDocument.value = { main: [] }
    sourceFormRecord.value = null
    sourceFormError.value = ''
    sourceTitle.value = '源文书'
    sourcePatientId.value = null
    sourceVisitId.value = null
  }

  async function openSource() {
    if (!Number.isFinite(id.value)) return
    sourceShow.value = true
    sourceLoading.value = true
    resetSourcePreview()
    try {
      const preview = await getAdverseSourceSheetPreview(id.value)
      if (preview.available && preview.config && preview.record) {
        const cfg = preview.config
        const rec = preview.record
        sourceTitle.value = cfg.name || cfg.code || '源文书'
        sourceFormConfig.value = cfg as unknown as SheetConfigData
        // 页眉 {{PatientName}} 等须展开为事件病人快照，否则只读预览显示占位符原文
        sourceFormDocument.value = fillPlaceholders(normalizeCeDocument(cfg.ceDocument), {
          ...sourceExternalParams.value,
          SheetName: sourceTitle.value,
        })
        sourcePatientId.value = rec.patientId || null
        sourceVisitId.value = rec.visitId || null
        sourceFormRecord.value = {
          record: {
            id: rec.id as unknown as number,
            sheetCode: rec.sheetCode,
            patientId: rec.patientId,
            visitId: rec.visitId,
            recordTime: rec.recordTime,
            submitTime: rec.submitTime,
            score: rec.score,
            status: rec.status as 1 | 2,
          },
          details: rec.details as RecordData['details'],
        }
        sourceFormKey.value += 1
        return
      }
      // CE 不可用时回退字段清单
      source.value = await getAdverseSourceSheet(id.value)
      sourceTitle.value = source.value.sheetName || source.value.sheetCode || '源文书'
      if (!source.value.available) {
        message.warning(source.value.message || preview.message || '无法打开源文书')
      } else if (preview.message) {
        message.info(preview.message)
      }
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '加载源文书失败')
      sourceShow.value = false
    } finally {
      sourceLoading.value = false
    }
  }

  onErrorCaptured((err) => {
    if (!sourceShow.value) return
    sourceFormError.value = err instanceof Error ? err.message : String(err)
    return false
  })

  function patientLabel(r: AdverseEvent): string {
    const name = (r.patientName || '').trim()
    if (!name) return '—'
    const bits = [name]
    const sex = (r.patientSex || '').trim()
    const age = (r.patientAge || '').trim()
    if (sex) bits.push(sex)
    if (age) bits.push(age)
    return bits.join(' · ')
  }

  function orgLabel(r: AdverseEvent): string {
    const ward = (r.wardName || '').trim() || (r.wardCode || '').trim()
    const dept = (r.deptName || '').trim() || (r.deptCode || '').trim()
    if (!ward && !dept) return '—'
    if (ward && dept) {
      const wardShow = r.wardName ? `${r.wardName}（${r.wardCode || '—'}）` : ward
      const deptShow = r.deptName ? `${r.deptName}（${r.deptCode || '—'}）` : dept
      return `${wardShow} / ${deptShow}`
    }
    if (ward) return r.wardName ? `${r.wardName}（${r.wardCode || '—'}）` : ward
    return r.deptName ? `${r.deptName}（${r.deptCode || '—'}）` : dept
  }

  function statusType(status: string): 'default' | 'info' | 'success' | 'warning' | 'error' {
    return adverseEventStatusType(status)
  }

  async function run(action: () => Promise<unknown>, ok: string) {
    saving.value = true
    try {
      await action()
      message.success(ok)
      returnShow.value = false
      returnComment.value = ''
      await load()
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '操作失败')
    } finally {
      saving.value = false
    }
  }

  function onStartAnalysis() {
    void run(() => startAnalysisAdverseEvent(id.value), '已进入分析')
  }

  function onReturn() {
    returnComment.value = ''
    returnShow.value = true
  }

  async function confirmReturn(): Promise<boolean> {
    const c = returnComment.value.trim()
    if (!c) {
      message.warning('退回须填写意见')
      return false
    }
    saving.value = true
    try {
      await returnAdverseEvent(id.value, c)
      message.success('已退回')
      returnComment.value = ''
      await load()
      return true
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '操作失败')
      return false
    } finally {
      saving.value = false
    }
  }

  function onSaveRca(finalize: boolean) {
    if (finalize) {
      if (!rcaForm.directCause.trim() || !rcaForm.rootCause.trim()) {
        message.warning('定稿须填写直接原因与根本原因')
        return
      }
    }
    void run(
      () =>
        saveAdverseRca(id.value, {
          reviewSummary: rcaForm.reviewSummary.trim() || null,
          directCause: rcaForm.directCause.trim() || null,
          rootCause: rcaForm.rootCause.trim() || null,
          fishbone: rcaForm.fishbone,
          responsibility: rcaForm.responsibility,
          finalize,
        }),
      finalize ? 'RCA 已定稿，进入整改' : 'RCA 已保存',
    )
  }

  function fillRootCauseFromFishbone() {
    const text = fishboneToRootCauseText(rcaForm.fishbone, fishboneCategories.value)
    if (!text) {
      message.warning('请先在鱼骨图中添加因素')
      return
    }
    rcaForm.rootCause = text
    message.success('已写入根本原因')
  }

  function partLabelsFromConfig(configJson: string | null | undefined) {
    const cfg = parseEvidenceConfig(configJson)
    const labels: string[] = []
    for (const item of cfg?.items || []) {
      const caption = String(item.caption || '').trim()
      if (caption) labels.push(caption)
    }
    return labels
  }

  function actionSubLines(action: AdverseAction): ActionSubLine[] {
    const lines: ActionSubLine[] = []
    for (const form of action.evidenceForms || []) {
      const parts = (form.labels?.length ? form.labels : partLabelsFromConfig(form.config)).filter(
        Boolean,
      )
      const name = (form.name || '').trim()
      const fallback = parts.length ? `证据（${parts.join('、')}）` : `证据${form.key}`
      const status = form.status ?? 0
      lines.push({
        key: `evidence:${form.key}`,
        label: name ? (parts.length ? `${name}（${parts.join('、')}）` : name) : fallback,
        kind: 'evidence',
        formKey: form.key,
        status,
        canView: Boolean(form.data) || status === 1 || status === 2,
      })
    }
    return lines
  }

  function pushPendingSub() {
    const name = pendingName.value.trim()
    if (name.length > 100) {
      message.warning('子措施名称过长')
      return
    }
    if (pendingSubs.value.length >= 5) {
      message.warning('一份措施最多 5 份证据')
      return
    }
    if (!pendingParts.value.length) {
      message.warning('证据至少勾选一项')
      return
    }
    const labels = TEMP_PART_OPTIONS.filter((p) => pendingParts.value.includes(p.value)).map(
      (p) => p.label,
    )
    const seq = pendingSubs.value.length + 1
    pendingSubs.value.push({
      key: `evidence:${seq}`,
      kind: 'evidence',
      name,
      parts: [...pendingParts.value],
      label: name ? `${name}（${labels.join('、')}）` : `证据（${labels.join('、')}）`,
    })
    pendingName.value = ''
    pendingParts.value = []
  }

  function removePendingSub(key: string) {
    pendingSubs.value = pendingSubs.value.filter((s) => s.key !== key)
  }

  function ownerOf(empNo: string) {
    const opt = userOptions.value.find((o) => o.value === empNo)
    return String((opt as SelectOption & { name?: string })?.name || opt?.label || empNo)
  }

  function onAddAction() {
    const content = actionForm.content.trim()
    if (!content) {
      message.warning('请填写措施内容')
      return
    }
    const empNo = (actionForm.ownerEmpNo || '').trim()
    if (!empNo) {
      message.warning('请选择责任人')
      return
    }
    const evidenceReqs = pendingSubs.value.map((s) => {
      const parts = new Set(s.parts || [])
      return {
        name: s.name,
        requireNote: parts.has('note'),
        requirePhoto: parts.has('photo'),
        requireVideo: parts.has('video'),
        requireFile: parts.has('file'),
      }
    })
    void run(async () => {
      await addAdverseAction(id.value, {
        content,
        ownerEmpNo: empNo,
        ownerName: ownerOf(empNo),
        dueDate: actionForm.dueDate || null,
        evidenceReqs,
      })
      actionForm.content = ''
      actionForm.ownerEmpNo = null
      actionForm.dueDate = null
      pendingName.value = ''
      pendingParts.value = []
      pendingSubs.value = []
    }, '措施已添加')
  }

  function parseEvidenceConfig(raw: string | null | undefined): SheetConfigData | null {
    if (!raw?.trim()) return null
    try {
      const cfg = JSON.parse(raw) as SheetConfigData
      return cfg && Array.isArray(cfg.items) ? cfg : null
    } catch {
      return null
    }
  }

  function parseEvidenceData(raw: string | null | undefined): RecordData | null {
    if (!raw?.trim()) return null
    try {
      return JSON.parse(raw) as RecordData
    } catch {
      return null
    }
  }

  function openEvidence(action: AdverseAction, formKey: string) {
    const form = (action.evidenceForms || []).find((f) => f.key === formKey)
    if (!form) {
      message.info('该证据不存在')
      return
    }
    const cfg = parseEvidenceConfig(form.config)
    const data = parseEvidenceData(form.data)
    if (!cfg || !(cfg.items?.length)) {
      message.info('该证据无表单')
      return
    }
    if (!data) {
      message.info('该证据尚未填写')
      return
    }
    evidenceTitle.value = (form.name || '').trim() || '完成证据'
    evidenceConfig.value = cfg
    evidenceRecord.value = data
    evidenceKey.value += 1
    evidenceShow.value = true
  }

  function openSubLine(action: AdverseAction, line: ActionSubLine) {
    if (!line.canView) {
      message.info('该证据尚未填写')
      return
    }
    if (line.formKey) openEvidence(action, line.formKey)
  }

  function followupType(result: string | null | undefined): 'success' | 'warning' | 'error' | 'default' {
    const hit = FOLLOWUP_OPTIONS.find((o) => o.value === result)
    return hit?.type ?? 'default'
  }

  function isWeakResult(result: string | null | undefined): boolean {
    return result === 'INEFFECTIVE' || result === 'PARTIAL'
  }

  function hasOpenAction(actions: AdverseAction[] | null | undefined): boolean {
    return (actions || []).some((action) => action.status === QC_WORK_STATUS.PENDING)
  }

  // 08-H1：结案门禁镜像后端——措施≥1、全部 DONE、全部 EFFECTIVE，否则不可结案
  const canCloseAdverse = computed(() => {
    const list = row.value?.actions || []
    return (
      row.value?.status === 'IMPROVING' &&
      list.length > 0 &&
      list.every((a) => a.status === QC_WORK_STATUS.DONE && a.followupResult === 'EFFECTIVE')
    )
  })

  function onFollowup(action: AdverseAction, result: string) {
    const opt = FOLLOWUP_OPTIONS.find((o) => o.value === result)
    const label = opt?.label || result
    if (!isWeakResult(result)) {
      dialog.warning({
        title: '效果追踪',
        content: `将该措施标记为「${label}」。`,
        positiveText: '确认',
        negativeText: '取消',
        onPositiveClick: () => run(() => followupAdverseAction(id.value, action.id, result), '已标为有效'),
      })
      return
    }
    const reason = ref('')
    dialog.warning({
      title: `打回：${label}`,
      content: () =>
        h('div', [
          h(
            'p',
            { style: 'margin: 0 0 8px; line-height: 1.5' },
            '措施退回未完成，原完成记录保留。责任人会在待办里看到打回原因。',
          ),
          h(NInput, {
            value: reason.value,
            type: 'textarea',
            rows: 3,
            maxlength: 1000,
            placeholder: '请填写打回原因',
            onUpdateValue: (value: string) => {
              reason.value = value
            },
          }),
        ]),
      positiveText: '打回',
      negativeText: '取消',
      onPositiveClick: () => {
        const text = reason.value.trim()
        if (!text) {
          message.warning('请填写打回原因')
          return false
        }
        return run(
          () => followupAdverseAction(id.value, action.id, result, text),
          '已打回，责任人需重新完成',
        )
      },
    })
  }

  function onDeleteAction(action: AdverseAction) {
    const returned =
      isWeakResult(action.followupResult) || !!(action.followupNote || '').trim()
    dialog.warning({
      title: '删除措施',
      content: returned
        ? `该措施已打回，删除后责任人待办与已填证据一并清除。确认删除「${action.content}」？`
        : `确认删除「${action.content}」？`,
      positiveText: '删除',
      negativeText: '取消',
      onPositiveClick: () => run(() => deleteAdverseAction(id.value, action.id), '已删除'),
    })
  }

  function onClose() {
    if (!canCloseAdverse.value) {
      message.warning('须至少一条整改措施全部完成并评为有效后方可结案')
      return
    }
    dialog.warning({
      title: '事件结案',
      content: '确认结案？',
      positiveText: '结案',
      negativeText: '取消',
      onPositiveClick: () => run(() => closeAdverseEvent(id.value), '已结案'),
    })
  }

  function canEditSubs(action: AdverseAction) {
    const st = row.value?.status
    return st === 'IMPROVING' && action.status === QC_WORK_STATUS.PENDING
  }

  function canFollow(action: AdverseAction) {
    const st = row.value?.status
    return st === 'IMPROVING' && action.status === QC_WORK_STATUS.DONE
  }

  return {
    router,
    uiNotice: message,
    loading,
    saving,
    row,
    returnShow,
    returnComment,
    sourceShow,
    sourceLoading,
    source,
    sourceFormConfig,
    sourceFormDocument,
    sourceFormRecord,
    sourceFormKey,
    sourceFormError,
    sourceTitle,
    sourcePatientId,
    sourceVisitId,
    sourceExternalParams,
    sourceUseCe,
    sourceHost,
    rcaForm,
    fishboneCategories,
    causePresets,
    actionForm,
    pendingName,
    pendingParts,
    pendingSubs,
    evidenceShow,
    evidenceTitle,
    evidenceConfig,
    evidenceRecord,
    evidenceKey,
    actionPresetOptions,
    userOptions,
    canHandle,
    steps,
    stepIndex,
    TEMP_PART_OPTIONS,
    showActionMenu,
    openSource,
    formatTime,
    patientLabel,
    orgLabel,
    statusType,
    onStartAnalysis,
    onReturn,
    confirmReturn,
    onSaveRca,
    fillRootCauseFromFishbone,
    emptyFishbone,
    actionSubLines,
    pushPendingSub,
    removePendingSub,
    onAddAction,
    openSubLine,
    followupType,
    isWeakResult,
    hasOpenAction,
    canCloseAdverse,
    onFollowup,
    onDeleteAction,
    onClose,
    canEditSubs,
    canFollow,
  }
}
