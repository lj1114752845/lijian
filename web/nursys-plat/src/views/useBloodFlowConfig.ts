import { computed, reactive, ref } from 'vue'
import { useMessage } from 'naive-ui'
import {
  deleteBloodFlowStep,
  listBloodFlowSteps,
  upsertBloodFlowStep,
  type BloodFlowStep,
} from '../api/bloodFlow'

export type ScanKey = 'bedNo' | 'wristband' | 'bag' | 'staff'

export const SCAN_OPTIONS: Array<{ key: ScanKey; label: string; step: Record<string, unknown> }> = [
  { key: 'bedNo', label: '床号', step: { op: 'scan', label: '床号', expect: 'pat.bedNo', scope: 'patient' } },
  { key: 'wristband', label: '腕带', step: { op: 'scan', label: '腕带', expect: 'pat.cureNo', scope: 'patient' } },
  { key: 'bag', label: '血袋', step: { op: 'scan', label: '血袋', expect: 'plan.barcode', scope: 'task' } },
  { key: 'staff', label: '复核人工牌', step: { op: 'scan', label: '复核人工牌', expect: 'staff.empNo', scope: 'task' } },
]

const EXPECT_TO_KEY: Record<string, ScanKey> = {
  'pat.bedNo': 'bedNo',
  'pat.cureNo': 'wristband',
  'plan.barcode': 'bag',
  'staff.empNo': 'staff',
}

const typeOptions = [
  { label: '执行', value: 'EXEC' },
  { label: '巡视', value: 'TOUR' },
  { label: '文书', value: 'RECORD' },
]

export function useBloodFlowConfig() {
  const message = useMessage()
  const loading = ref(false)
  const rows = ref<BloodFlowStep[]>([])
  const show = ref(false)
  const saving = ref(false)
  const stepSaving = ref('')

  const form = reactive({
    id: '',
    category: 'BLOOD',
    flowVersion: 1,
    action: '',
    actionName: '',
    stepType: 'EXEC',
    isEntry: false,
    sortNo: 10,
    required: false,
    enabled: true,
    hisWriteback: false,
    scanKeys: [] as ScanKey[],
    requireSecondCheck: false,
    sheetCode: '',
    extractJsonata: '',
    availableStages: [] as string[],
    uiExtra: {} as Record<string, unknown>,
    intervalMinutes: 15 as number | null,
    enforceInterval: true,
  })

  const isIntervalStep = computed(() => form.stepType === 'TOUR')
  const isRecordStep = computed(() => form.stepType === 'RECORD')
  const isSheetStep = computed(() => form.stepType === 'RECORD')

  const stageOptions = computed(() =>
    [...rows.value]
      .filter(
        (row) => row.category === form.category && row.flowVersion === form.flowVersion && !row.isEntry,
      )
      .sort((a, b) => a.sortNo - b.sortNo)
      .map((row) => ({
        label: `${row.action} ${row.actionName}`,
        value: row.action.trim().toUpperCase(),
      })),
  )

  const currentVersion = computed(() => rows.value[0]?.flowVersion ?? 1)

  async function load() {
    loading.value = true
    try {
      rows.value = await listBloodFlowSteps()
    } catch (e) {
      message.error(e instanceof Error ? e.message : '加载失败')
    } finally {
      loading.value = false
    }
  }

  async function toggleStepWriteback(row: BloodFlowStep, enabled: boolean) {
    stepSaving.value = row.id
    try {
      const vo = await upsertBloodFlowStep({
        id: row.id,
        category: row.category,
        flowVersion: row.flowVersion,
        action: row.action,
        actionName: row.actionName,
        stepType: row.stepType,
        isEntry: row.isEntry,
        sortNo: row.sortNo,
        required: row.required,
        enabled: row.enabled,
        hisWriteback: enabled,
        scan: row.scan ?? [],
        uiOptions: row.uiOptions ?? null,
      })
      row.hisWriteback = vo.hisWriteback
      message.success(vo.hisWriteback ? '该节点执行前需 HIS ACK' : '该节点只记本地')
    } catch (e) {
      message.error(e instanceof Error ? e.message : '保存节点开关失败')
    } finally {
      stepSaving.value = ''
    }
  }

  function resetForm() {
    form.id = ''
    form.category = 'BLOOD'
    form.flowVersion = 1
    form.action = ''
    form.actionName = ''
    form.stepType = 'EXEC'
    form.isEntry = false
    form.sortNo = 10
    form.required = false
    form.enabled = true
    form.hisWriteback = false
    form.scanKeys = []
    form.requireSecondCheck = false
    form.sheetCode = ''
    form.extractJsonata = ''
    form.availableStages = []
    form.uiExtra = {}
    form.intervalMinutes = 15
    form.enforceInterval = true
  }

  function openCreate() {
    resetForm()
    const maxSort = rows.value.reduce((max, row) => Math.max(max, row.sortNo), 0)
    form.sortNo = maxSort + 10
    show.value = true
  }

  async function removeStep(row: BloodFlowStep) {
    try {
      await deleteBloodFlowStep(row.id)
      message.success('已删除流程步骤')
      await load()
    } catch (e) {
      message.error(e instanceof Error ? e.message : '删除失败')
    }
  }

  const DELETE_DELAY_SECONDS = 3
  const deleteTarget = ref<BloodFlowStep | null>(null)
  const deleteCountdown = ref(0)
  let deleteTimer: ReturnType<typeof setInterval> | null = null

  function clearDeleteCountdown() {
    if (deleteTimer) {
      clearInterval(deleteTimer)
      deleteTimer = null
    }
    deleteTarget.value = null
    deleteCountdown.value = 0
  }

  function startDeleteCountdown(row: BloodFlowStep) {
    clearDeleteCountdown()
    deleteTarget.value = row
    deleteCountdown.value = DELETE_DELAY_SECONDS
    deleteTimer = setInterval(() => {
      if (deleteCountdown.value > 0) deleteCountdown.value -= 1
      if (deleteCountdown.value <= 0 && deleteTimer) {
        clearInterval(deleteTimer)
        deleteTimer = null
      }
    }, 1000)
  }

  function confirmDelete(row: BloodFlowStep): boolean {
    if (deleteTarget.value?.id !== row.id || deleteCountdown.value > 0) return false
    clearDeleteCountdown()
    void removeStep(row)
    return true
  }

  function openEdit(row: BloodFlowStep) {
    form.id = row.id
    form.category = row.category
    form.flowVersion = row.flowVersion
    form.action = row.action
    form.actionName = row.actionName
    form.stepType = row.stepType
    form.isEntry = row.isEntry === true
    form.sortNo = row.sortNo
    form.required = row.required
    form.enabled = row.enabled
    form.hisWriteback = row.hisWriteback === true
    form.scanKeys = (row.scan ?? [])
      .map((scan) => EXPECT_TO_KEY[String(scan.expect ?? '').trim()])
      .filter((key): key is ScanKey => key != null)
    const ui: Record<string, unknown> = { ...(row.uiOptions ?? {}) }
    form.requireSecondCheck = ui.requireSecondCheck === true
    const minutes = Number(ui.intervalMinutes)
    form.intervalMinutes = Number.isFinite(minutes) && minutes > 0 ? minutes : 15
    form.enforceInterval = ui.enforceInterval !== false
    form.sheetCode = typeof ui.sheetCode === 'string' ? ui.sheetCode : ''
    form.extractJsonata = typeof ui.extractJsonata === 'string' ? ui.extractJsonata : ''
    form.availableStages = Array.isArray(ui.availableStages)
      ? (ui.availableStages as unknown[]).map((value) => String(value).trim().toUpperCase()).filter(Boolean)
      : []
    delete ui.requireSecondCheck
    delete ui.requireBedsideCheck
    delete ui.intervalMinutes
    delete ui.enforceInterval
    delete ui.sheetCode
    delete ui.extractJsonata
    delete ui.availableStages
    delete ui.receiveMode
    form.uiExtra = ui
    show.value = true
  }

  async function submit() {
    if (!form.action.trim() || !form.actionName.trim()) {
      message.warning('动作编码和名称不能为空')
      return
    }
    if (form.stepType === 'RECORD' && !form.sheetCode.trim()) {
      message.warning('文书类型必须填写文书编码')
      return
    }
    const scan = form.scanKeys.map((key) => ({ ...SCAN_OPTIONS.find((option) => option.key === key)!.step }))
    const uiOptions: Record<string, unknown> = { ...form.uiExtra }
    uiOptions.requireSecondCheck = form.requireSecondCheck
    if (isIntervalStep.value) {
      uiOptions.intervalMinutes = form.intervalMinutes ?? 15
      uiOptions.enforceInterval = form.enforceInterval
    }
    if (isSheetStep.value) {
      const sheet = form.sheetCode.trim()
      if (sheet) uiOptions.sheetCode = sheet
      const extract = form.extractJsonata.trim()
      if (extract) uiOptions.extractJsonata = extract
    }
    if (form.isEntry && form.availableStages.length > 0) {
      uiOptions.availableStages = form.availableStages
    }
    saving.value = true
    try {
      await upsertBloodFlowStep({
        id: form.id || undefined,
        category: form.category.trim() || 'BLOOD',
        flowVersion: form.flowVersion,
        action: form.action.trim().toUpperCase(),
        actionName: form.actionName.trim(),
        stepType: form.stepType,
        isEntry: form.isEntry,
        sortNo: form.sortNo,
        required: form.required,
        enabled: form.enabled,
        hisWriteback: form.hisWriteback,
        scan,
        uiOptions,
      })
      message.success('已保存')
      show.value = false
      await load()
    } catch (e) {
      message.error(e instanceof Error ? e.message : '保存失败')
    } finally {
      saving.value = false
    }
  }

  return {
    loading,
    rows,
    show,
    saving,
    stepSaving,
    form,
    isIntervalStep,
    isRecordStep,
    isSheetStep,
    stageOptions,
    currentVersion,
    typeOptions,
    SCAN_OPTIONS,
    load,
    toggleStepWriteback,
    openCreate,
    openEdit,
    submit,
    deleteTarget,
    deleteCountdown,
    startDeleteCountdown,
    confirmDelete,
    clearDeleteCountdown,
  }
}
