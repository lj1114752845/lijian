import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useDialog } from 'naive-ui'
import type { SelectOption } from 'naive-ui'
import { listCheckAssigneeRoles, listUserLookups } from '../api/lookup'
import {
  assignCheckIssue,
  cancelCheckPlan,
  closeCheckPlan,
  createCheckIssue,
  deleteCheckIssue,
  getCheckPlan,
  saveCheckRecord,
  startCheckPlan,
  submitCheckRecord,
  type QcCheckEvidenceForm,
  type QcCheckPlan,
  type QcCheckScore,
} from '../api/check'
import { ApiError } from '../api/http'
import { buildAssigneeOptions } from '../utils/assigneeOptions'
import { isEarlyStart } from '../utils/checkPlanSchedule'
import { checkPlanStatusType } from '../utils/checkStatusTag'
import { useQcRealtimeReload } from './useQcRealtimeBridge'
import { QC_WORK_STATUS } from '../utils/qcWorkStatus'
import { createUiNotice } from '../utils/uiNotice'
import {
  TEMP_PART_OPTIONS,
  type IssueDraft,
  type ScoreDraft,
} from './checkPlan/checkPlanDetailTypes'
import {
  applyDefaultOwners as applyDefaultOwnersTo,
  emptyIssueDraft as createEmptyIssueDraft,
  encodeSubs,
  subsFromIssue,
} from './checkPlan/checkPlanIssueDraft'
import {
  evidenceFillLabel as evidenceFillLabelOf,
  evidencePickRowsOf,
  evidenceReady as evidenceReadyOf,
  hasScoreEvidence as hasScoreEvidenceOf,
  isSelfItem as isSelfItemOf,
  scoreEvidenceFormsOf,
  scoreMetaOf,
} from './checkPlan/checkPlanScoreEvidence'
import { createCheckPlanEvidenceActions } from './checkPlan/checkPlanEvidenceActions'
import {
  canFollowIssueOf,
  followupTypeOf,
  issueEvidenceDisplayLinesOf,
  openFollowupDialog,
} from './checkPlan/checkPlanIssueFollowup'

export type { IssueDraft, IssueSubDraft, ScoreDraft } from './checkPlan/checkPlanDetailTypes'
export { TEMP_PART_OPTIONS } from './checkPlan/checkPlanDetailTypes'

/**
 * 检查计划详情：打分草稿、交证本地拼、整改问题、SSE keepLocal。
 */
export function useCheckPlanDetail() {
  const route = useRoute()
  const router = useRouter()
  const message = createUiNotice()
  const dialog = useDialog()

  const loading = ref(false)
  const saving = ref(false)
  const plan = ref<QcCheckPlan | null>(null)
  const userOptions = ref<SelectOption[]>([])
  /** QC.CHECK_ASSIGNEE_ROLES；空=不按角色限制 */
  const checkAssigneeRoles = ref<string[]>([])
  const checkAssigneeRolesLoaded = ref(false)

  const summary = ref('')
  const scores = ref<ScoreDraft[]>([])
  const issues = ref<IssueDraft[]>([])

  /** 本病区计划执行人；整改问题默认指给他，单条可改。 */
  const defaultOwnerEmpNo = computed(() => plan.value?.assigneeEmpNo?.trim() || null)

  function emptyIssueDraft(): IssueDraft {
    return createEmptyIssueDraft(defaultOwnerEmpNo.value)
  }

  /** 未选手动责任人的问题，回落到病区执行人。 */
  function applyDefaultOwners() {
    applyDefaultOwnersTo(issues.value, defaultOwnerEmpNo.value)
  }

  const id = computed(() => Number(route.params.id))
  const editing = computed(
    () =>
      !!plan.value &&
      plan.value.status === 'IN_PROGRESS' &&
      plan.value.record?.status === 'DRAFT',
  )
  const improving = computed(() => plan.value?.status === 'IMPROVING')
  const canClose = computed(() => {
    if (!improving.value || !plan.value?.record) return false
    const list = plan.value.record.issues || []
    // 无问题也可完成检查；有问题则须全部 DONE 且评为有效
    return (
      list.length === 0 ||
      list.every((i) => i.status === QC_WORK_STATUS.DONE && i.followupResult === 'EFFECTIVE')
    )
  })

  async function loadCheckAssigneeRoles() {
    try {
      checkAssigneeRoles.value = await listCheckAssigneeRoles()
    } catch {
      checkAssigneeRoles.value = []
    } finally {
      checkAssigneeRolesLoaded.value = true
    }
  }

  async function loadUsers(wardCode: string | null | undefined, keepEmpNo?: string | null) {
    if (!wardCode?.trim()) {
      userOptions.value = []
      return
    }
    try {
      const users = await listUserLookups(wardCode.trim())
      userOptions.value = buildAssigneeOptions(users, checkAssigneeRoles.value, {
        keepEmpNo,
        labelStyle: 'nameRole',
      })
    } catch {
      userOptions.value = []
    }
  }

  async function load(opts?: { keepLocalScores?: boolean }) {
    loading.value = true
    try {
      if (!checkAssigneeRolesLoaded.value) await loadCheckAssigneeRoles()
      plan.value = await getCheckPlan(id.value)
      // IN_PROGRESS 打分草稿 + IMPROVING 未落库新建问题：SSE/裸 load 默认 keep，避免冲掉本地
      const editingScores =
        plan.value.status === 'IN_PROGRESS' && plan.value.record?.status === 'DRAFT'
      const hasLocalNewIssues = issues.value.some((i) => i.id == null)
      const keep = opts?.keepLocalScores ?? (editingScores || hasLocalNewIssues)
      syncDrafts({ keepLocalScores: keep })
      await loadUsers(plan.value.wardCode, plan.value.assigneeEmpNo)
    } catch (e) {
      message.error(e instanceof Error ? e.message : '加载失败')
      plan.value = null
    } finally {
      loading.value = false
    }
  }

  function hydrateEvidenceDraft(
    forms: QcCheckEvidenceForm[] | undefined,
  ): Record<string, Record<string, unknown>> {
    const out: Record<string, Record<string, unknown>> = {}
    for (const f of forms || []) {
      if (f.data?.trim()) {
        try {
          const parsed = JSON.parse(f.data) as Record<string, unknown>
          if (parsed && typeof parsed === 'object') out[f.key] = parsed
        } catch {
          out[f.key] = {}
        }
      } else if (f.done) {
        out[f.key] = {}
      }
    }
    return out
  }

  function syncDrafts(opts?: { keepLocalScores?: boolean }) {
    const rec = plan.value?.record
    const keep = !!opts?.keepLocalScores
    const prevScores = keep
      ? new Map(scores.value.map((s) => [s.itemId, s] as const))
      : null
    const localNewIssues = keep ? issues.value.filter((i) => i.id == null) : []
    if (!keep) summary.value = rec?.summary || ''
    scores.value = (rec?.scores || []).map((s) => {
      const prev = prevScores?.get(s.itemId)
      const fromServer = hydrateEvidenceDraft(s.evidenceForms)
      return {
        itemId: s.itemId,
        result: keep && prev ? prev.result : s.result,
        remark: keep && prev ? prev.remark : s.remark || '',
        evidenceDataByKey:
          keep && prev ? { ...fromServer, ...prev.evidenceDataByKey } : fromServer,
      }
    })
    issues.value = [
      ...(rec?.issues || []).map((i) => ({
        ...emptyIssueDraft(),
        id: i.id,
        itemId: i.itemId,
        description: i.description,
        severity: i.severity || 'MINOR',
        ownerEmpNo: i.ownerEmpNo || defaultOwnerEmpNo.value || null,
        dueDate: i.dueDate || null,
        cureNo: i.cureNo || '',
        subs: subsFromIssue(i),
      })),
      ...localNewIssues,
    ]
  }

  watch(id, () => {
    scores.value = []
    issues.value = []
    summary.value = ''
    void load({ keepLocalScores: false })
  })
  onMounted(() => void load({ keepLocalScores: false }))

  // SSE：默认 keepLocal（执行中草稿）；显式 false 仅在用户操作路径
  useQcRealtimeReload(
    ['CHECK_CHANGED'],
    () => load(),
    (e) => e.planId == null || e.planId === id.value,
  )

  const statusType = checkPlanStatusType

  function ownerNameOf(empNo: string | null): string | null {
    if (!empNo) return null
    if (
      plan.value?.assigneeEmpNo &&
      empNo.trim().toUpperCase() === plan.value.assigneeEmpNo.trim().toUpperCase() &&
      plan.value.assigneeName
    ) {
      return plan.value.assigneeName
    }
    const opt = userOptions.value.find((o) => o.value === empNo)
    return String((opt as SelectOption & { name?: string })?.name || opt?.label || empNo)
  }

  function buildPayload() {
    return {
      summary: summary.value.trim() || null,
      // 证据走 saveCheckScoreEvidence；执行中不提交整改问题
      scores: scores.value.map((s) => ({
        itemId: s.itemId,
        result: s.result,
        remark: s.remark.trim() || null,
      })),
      issues: [] as [],
    }
  }

  function issueDraftEditable(issue: IssueDraft): boolean {
    return improving.value && issue.id == null
  }

  const startModal = ref(false)
  const starting = ref(false)

  function openStart() {
    const planned = plan.value?.plannedDate
    if (isEarlyStart(planned)) {
      dialog.warning({
        title: '提前开始',
        content: `计划检查日为 ${(planned || '').slice(0, 10)}，今天尚未到日。确认提前开始？`,
        positiveText: '提前开始',
        negativeText: '取消',
        onPositiveClick: () => {
          startModal.value = true
        },
      })
      return
    }
    startModal.value = true
  }

  async function confirmStart(notifyAssignee: boolean) {
    starting.value = true
    saving.value = true
    try {
      await startCheckPlan(id.value, { notifyAssignee })
      message.success(notifyAssignee ? '已开始检查并通知执行人' : '已开始检查')
      startModal.value = false
      await load({ keepLocalScores: false })
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : '操作失败')
    } finally {
      starting.value = false
      saving.value = false
    }
  }

  async function onSave() {
    saving.value = true
    try {
      await saveCheckRecord(id.value, buildPayload())
      message.success('已保存')
      await load({ keepLocalScores: false })
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : '保存失败')
    } finally {
      saving.value = false
    }
  }

  async function doSubmit(_openIssues: IssueDraft[]) {
    saving.value = true
    try {
      await submitCheckRecord(id.value, buildPayload())
      message.success('已提交，进入整改')
      await load({ keepLocalScores: false })
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : '提交失败')
    } finally {
      saving.value = false
    }
  }

  function scoreMeta(itemId: number): QcCheckScore | undefined {
    return scoreMetaOf(plan.value?.record?.scores, itemId)
  }

  function isSelfItem(itemId: number): boolean {
    return isSelfItemOf(scoreMeta(itemId))
  }

  function scoreEvidenceForms(itemId: number): QcCheckEvidenceForm[] {
    return scoreEvidenceFormsOf(scoreMeta(itemId))
  }

  function hasScoreEvidence(itemId: number): boolean {
    return hasScoreEvidenceOf(scoreEvidenceForms(itemId))
  }

  function evidenceReady(itemId: number, draft: ScoreDraft): boolean {
    return evidenceReadyOf(scoreEvidenceForms(itemId), draft)
  }

  function evidenceFillLabel(itemId: number, draft: ScoreDraft): string {
    return evidenceFillLabelOf(scoreEvidenceForms(itemId), draft)
  }

  const evidenceModalShow = ref(false)
  const evidenceModalReadonly = ref(false)
  const evidenceTarget = ref<{ itemId: number; form: QcCheckEvidenceForm } | null>(null)

  /** 多份证据时先选交/看哪一份（打分条目） */
  const evidencePickShow = ref(false)
  const evidencePickItemId = ref<number | null>(null)
  const evidencePickReadonly = ref(false)

  function issueServerRow(issueId: number | null | undefined) {
    if (issueId == null) return undefined
    return plan.value?.record?.issues?.find((x) => x.id === issueId)
  }

  /** 责任人/完成日：整改中新建或待整改可改；执行中不建问题 */
  function issueAssignEditable(issue: IssueDraft): boolean {
    if (!improving.value) return false
    if (issue.id == null) return true
    return issueServerRow(issue.id)?.status === QC_WORK_STATUS.PENDING
  }

  const evidencePickRows = computed(() => {
    const itemId = evidencePickItemId.value
    if (itemId == null) return []
    const draft = scores.value.find((s) => s.itemId === itemId)
    return evidencePickRowsOf(scoreEvidenceForms(itemId), draft)
  })

  const {
    openIssueEvidenceForm,
    openScoreEvidence,
    onPickEvidenceFormClick,
    onScoreEvidenceDone,
  } = createCheckPlanEvidenceActions({
    scores,
    plan,
    planId: () => id.value,
    saving,
    message,
    evidenceModalShow,
    evidenceModalReadonly,
    evidenceTarget,
    evidencePickShow,
    evidencePickItemId,
    evidencePickReadonly,
    isSelfItem,
    scoreEvidenceForms,
    evidenceReady,
    scoreMeta,
  })

  async function onSubmit() {
    const evidenceMissing = scores.value.filter((s) => !evidenceReady(s.itemId, s))
    if (evidenceMissing.length) {
      message.warning('请先交齐条目证据（自查项由病区任务交证）')
      return
    }
    const missing = scores.value.filter((s) => {
      const meta = scoreMeta(s.itemId)
      if (!meta?.required) return false
      return !s.result
    })
    if (missing.length) {
      message.warning('请先完成全部必填条目打分（含自查项）')
      return
    }

    const { got, max } = liveScore.value
    const notFull = max > 0 && got < max
    dialog.warning({
      title: '提交检查',
      content: notFull
        ? `当前得分 ${got} / ${max}。提交后进入整改中，可再添加整改问题；无问题也可直接完成检查。确认？`
        : '提交后不可再改打分，将进入整改中；无问题也可直接完成检查。确认？',
      positiveText: '提交',
      negativeText: '取消',
      onPositiveClick: () => doSubmit([]),
    })
  }

  async function persistNewIssue(issue: IssueDraft) {
    applyDefaultOwners()
    if (issue.itemId == null) {
      message.warning('请选择关联条目')
      return
    }
    if (!issue.description.trim()) {
      message.warning('请填写问题描述')
      return
    }
    if (!issue.severity?.trim()) {
      message.warning('请选择严重程度')
      return
    }
    const owner = issue.ownerEmpNo || defaultOwnerEmpNo.value
    if (!owner?.trim()) {
      message.warning('请指定整改责任人')
      return
    }
    const { evidenceReqs } = encodeSubs(issue.subs)
    saving.value = true
    try {
      await createCheckIssue(id.value, {
        itemId: issue.itemId,
        description: issue.description.trim(),
        severity: issue.severity || 'MINOR',
        ownerEmpNo: owner,
        ownerName: ownerNameOf(owner),
        dueDate: issue.dueDate,
        cureNo: issue.cureNo.trim() || null,
        evidenceReqs,
      })
      message.success('已添加整改问题')
      // 先移除已保存那条的本地草稿，再 keepLocal 重载：该条由服务端行替换，其余未落库新建草稿保留
      issues.value = issues.value.filter((i) => i !== issue)
      await load({ keepLocalScores: true })
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : '添加失败')
    } finally {
      saving.value = false
    }
  }

  function onCancel() {
    const st = plan.value?.status
    if (st !== 'PLANNED' && st !== 'IN_PROGRESS') {
      message.warning('当前状态不可取消')
      return
    }
    const inProgress = st === 'IN_PROGRESS'
    dialog.warning({
      title: '取消计划',
      content: inProgress
        ? '取消后将丢弃草稿打分，并取消已下发的护理交证/整改任务。确认取消？'
        : '确认取消该检查计划？',
      positiveText: '取消计划',
      negativeText: '返回',
      onPositiveClick: async () => {
        try {
          await cancelCheckPlan(id.value)
          message.success('已取消')
          await load({ keepLocalScores: false })
        } catch (e) {
          message.error(e instanceof ApiError ? e.message : '操作失败')
        }
      },
    })
  }

  async function onAssign(issue: IssueDraft) {
    if (!issue.id) return
    if (!issue.ownerEmpNo) {
      if (defaultOwnerEmpNo.value) {
        issue.ownerEmpNo = defaultOwnerEmpNo.value
      } else {
        message.warning('请选择责任人')
        return
      }
    }
    const { evidenceReqs } = encodeSubs(issue.subs)
    saving.value = true
    try {
      await assignCheckIssue(id.value, issue.id, {
        ownerEmpNo: issue.ownerEmpNo,
        ownerName: ownerNameOf(issue.ownerEmpNo) || issue.ownerEmpNo,
        dueDate: issue.dueDate,
        cureNo: issue.cureNo.trim() || null,
        evidenceReqs,
      })
      message.success('已指派')
      await load()
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : '指派失败')
    } finally {
      saving.value = false
    }
  }

  function canFollowIssue(issueId: number | null | undefined): boolean {
    return canFollowIssueOf(improving.value, issueId, issueServerRow(issueId))
  }

  function followupType(result: string | null | undefined): 'success' | 'error' | 'default' {
    return followupTypeOf(result)
  }

  function onFollowup(issue: IssueDraft, result: string) {
    openFollowupDialog({
      issue,
      result,
      planId: id.value,
      dialog,
      message,
      reload: load,
      setSaving: (v) => {
        saving.value = v
      },
    })
  }

  function issueEvidenceDisplayLines(issue: IssueDraft): Array<{
    key: string
    label: string
    form: QcCheckEvidenceForm | null
    viewable: boolean
  }> {
    return issueEvidenceDisplayLinesOf(issue, issueServerRow(issue.id))
  }

  async function onClose() {
    if (!canClose.value) return
    const noIssues = !(plan.value?.record?.issues?.length)
    dialog.warning({
      title: '完成检查',
      content: noIssues
        ? '当前无整改问题，确认完成本次检查？'
        : '整改问题均已完成并评为有效，确认完成本次检查？',
      positiveText: '完成检查',
      negativeText: '取消',
      onPositiveClick: async () => {
        saving.value = true
        try {
          await closeCheckPlan(id.value)
          message.success('检查已完成')
          await load({ keepLocalScores: false })
        } catch (e) {
          message.error(e instanceof ApiError ? e.message : '完成检查失败')
        } finally {
          saving.value = false
        }
      },
    })
  }

  function addIssue() {
    if (!improving.value) {
      message.warning('请先提交打分，进入整改后再添加问题')
      return
    }
    applyDefaultOwners()
    issues.value.push(emptyIssueDraft())
  }

  async function removeIssue(idx: number) {
    const issue = issues.value[idx]
    if (!issue) return
    if (issue.id == null) {
      issues.value.splice(idx, 1)
      return
    }
    if (!improving.value || issueServerRow(issue.id)?.status !== QC_WORK_STATUS.PENDING) {
      message.warning('仅待整改问题可删除')
      return
    }
    dialog.warning({
      title: '删除问题',
      content: '确认删除该整改问题？已下发的护理待办将取消。',
      positiveText: '删除',
      negativeText: '取消',
      onPositiveClick: async () => {
        saving.value = true
        try {
          await deleteCheckIssue(id.value, issue.id!)
          message.success('已删除')
          // keepLocal 重载：被删行随服务端数据消失（有 id 不属于本地新建草稿），其余未落库新建草稿保留
          await load({ keepLocalScores: true })
        } catch (e) {
          message.error(e instanceof ApiError ? e.message : '删除失败')
        } finally {
          saving.value = false
        }
      },
    })
  }

  function pushIssueSub(issue: IssueDraft) {
    const name = issue.pendingName.trim()
    if (name.length > 100) {
      message.warning('子项名称过长')
      return
    }
    if (issue.subs.length >= 5) {
      message.warning('一个问题最多 5 份证据')
      return
    }
    if (!issue.pendingParts.length) {
      message.warning('证据至少勾选一项')
      return
    }
    const labels = TEMP_PART_OPTIONS.filter((p) => issue.pendingParts.includes(p.value)).map(
      (p) => p.label,
    )
    const seq = issue.subs.length + 1
    issue.subs.push({
      key: `evidence:${seq}`,
      kind: 'evidence',
      name,
      parts: [...issue.pendingParts],
      label: name ? `${name}（${labels.join('、')}）` : `证据（${labels.join('、')}）`,
    })
    issue.pendingName = ''
    issue.pendingParts = []
  }

  function removeIssueSub(issue: IssueDraft, key: string) {
    issue.subs = issue.subs.filter((s) => s.key !== key)
  }

  /** 关联条目下拉：左侧带当前评定结果（跟打分草稿，未选则未评） */
  function scoreResultLabelOf(itemId: number): string {
    const draft = scores.value.find((s) => s.itemId === itemId)
    const raw = (draft?.result || scoreMeta(itemId)?.result || '').trim().toUpperCase()
    if (raw === 'PASS') return '合格'
    if (raw === 'FAIL') return '不合格'
    if (raw === 'NA') return '不适用'
    return '未评'
  }

  const itemOptions = computed(() =>
    (plan.value?.record?.scores || []).map((s) => ({
      label: `【${scoreResultLabelOf(s.itemId)}】${s.itemContent}`,
      value: s.itemId,
    })),
  )

  function scoreLabel(itemId: number): {
    content: string
    maxScore: number
    required: boolean
    itemRoleLabel: string
    self: boolean
  } {
    const m = scoreMeta(itemId)
    return {
      content: m?.itemContent || '',
      maxScore: m?.maxScore ?? 0,
      required: m?.required ?? false,
      itemRoleLabel: m?.itemRoleLabel || '',
      self: isSelfItem(itemId),
    }
  }

  /** 分母=已评（PASS/FAIL）条目满分合计，NA/未评不计入分母；得分=合格条目累加（与后端 computeTotals 口径一致） */
  const liveScore = computed(() => {
    let got = 0
    let max = 0
    for (const draft of scores.value) {
      if (draft.result !== 'PASS' && draft.result !== 'FAIL') continue
      const itemMax = scoreLabel(draft.itemId).maxScore
      max += itemMax
      if (draft.result === 'PASS') got += itemMax
    }
    const passRate = max > 0 ? Math.round((got / max) * 1000) / 10 : null
    return { got, max, passRate }
  })

  return {
    router,
    uiNotice: message,
    loading,
    saving,
    plan,
    userOptions,
    summary,
    scores,
    issues,
    defaultOwnerEmpNo,
    editing,
    improving,
    canClose,
    startModal,
    starting,
    evidenceModalShow,
    evidenceModalReadonly,
    evidenceTarget,
    evidencePickShow,
    evidencePickReadonly,
    evidencePickRows,
    itemOptions,
    liveScore,
    TEMP_PART_OPTIONS,
    statusType,
    issueDraftEditable,
    issueAssignEditable,
    issueServerRow,
    openStart,
    confirmStart,
    onSave,
    onSubmit,
    onCancel,
    onClose,
    openScoreEvidence,
    onPickEvidenceFormClick,
    onScoreEvidenceDone,
    openIssueEvidenceForm,
    hasScoreEvidence,
    evidenceReady,
    evidenceFillLabel,
    scoreLabel,
    addIssue,
    removeIssue,
    persistNewIssue,
    onAssign,
    canFollowIssue,
    followupType,
    onFollowup,
    issueEvidenceDisplayLines,
    pushIssueSub,
    removeIssueSub,
  }
}
