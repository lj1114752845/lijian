/**
 * 归档后护理措施勾选弹窗：状态 + 确认/跳过逻辑。
 * 打开时冻结病人/文书上下文，避免切人后串号开计划。
 */
import { ref } from 'vue'
import { useDialog, useMessage, type SelectOption } from 'naive-ui'
import { applyCareMeasures, type CareMeasureItem, type CareMeasurePrompt } from '../../api/careMeasures'
import type { SheetConfigData } from '@sheet/core'
import type { Ref } from 'vue'
import type { SheetEditorIdentity } from '../../sheet/editorIdentity'

/** 对齐 CV06.00.228 值含义 + 临床常用 TID/QN；间隔码保留巡视常用写法 */
const MEASURE_FREQ_BASE: SelectOption[] = [
  { label: '单次 ST', value: 'ST' },
  { label: '一日一次 QD', value: 'QD' },
  { label: '一日两次 BID', value: 'BID' },
  { label: '一日三次 TID', value: 'TID' },
  { label: '一日四次 QID', value: 'QID' },
  { label: '睡前 HS', value: 'HS' },
  { label: '每晚 QN', value: 'QN' },
  { label: '隔日 QOD', value: 'QOD' },
  { label: '每周 QW', value: 'QW' },
  { label: '每周两次 BIW', value: 'BIW' },
  { label: 'q30m', value: 'q30m' },
  { label: 'q1h', value: 'q1h' },
  { label: 'q2h', value: 'q2h' },
  { label: 'q3h', value: 'q3h' },
  { label: 'q4h', value: 'q4h' },
  { label: 'q6h', value: 'q6h' },
  { label: 'q8h', value: 'q8h' },
  { label: 'q12h', value: 'q12h' },
  { label: 'q24h', value: 'q24h' },
]

export function measureFreqOptions(defaultFreq?: string | null): SelectOption[] {
  const base = [...MEASURE_FREQ_BASE]
  const d = (defaultFreq ?? '').trim()
  if (d && !base.some((o) => o.value === d)) {
    base.unshift({ label: `模板 ${d}`, value: d })
  }
  return base
}

export const MEASURE_GENERATE_COUNT_UNLIMITED = -1
export const CUSTOM_MEASURE_GENERATE_COUNT = 0

export function isCustomGenerateCount(value: number | null | undefined) {
  return value == null || value !== MEASURE_GENERATE_COUNT_UNLIMITED
}

export function measureGenerateCountOptions(current?: number | null): SelectOption[] {
  const options: SelectOption[] = [
    { label: '不限次数', value: MEASURE_GENERATE_COUNT_UNLIMITED },
  ]
  if (current != null && current > 0) {
    options.push({ label: `自定义 ${current} 次`, value: current })
  }
  options.push({ label: '自定义次数', value: CUSTOM_MEASURE_GENERATE_COUNT })
  return options
}

export function isIntervalMeasure(item: CareMeasureItem) {
  return (item.execType || 'patrol') === 'patrol' && (item.freq || 'ST').trim().toUpperCase() !== 'ST'
}

export function measureStateClass(value: boolean) {
  return value ? 'measure-state-yes' : 'measure-state-no'
}

export function measureReplacementNotice(item: CareMeasureItem) {
  if (item.active && item.executed) {
    return '该措施已有执行记录，也有当前未执行实例。确认后将保留完成记录，取消当前实例及待办，并按本次配置重新生成。'
  }
  if (item.active) {
    return '该措施当前有未执行实例。确认后将取消原实例及待办，并按本次配置重新生成。'
  }
  if (item.executed) {
    return '该措施已有执行记录。确认后将保留历史记录，并新开一个措施实例。'
  }
  return '该措施已有已停止的历史实例。确认后将按本次配置新开一个措施实例。'
}

export function validGenerateCount(value: number | null | undefined) {
  return value != null && (value === -1 || (Number.isInteger(value) && value >= 1))
}

export function useAssessMeasurePrompt(deps: {
  editorIdentity: Ref<SheetEditorIdentity | null>
  activeSheetCode: Ref<string>
  formConfig: Ref<SheetConfigData | null>
}) {
  const message = useMessage()
  const dialog = useDialog()

  const measurePromptVisible = ref(false)
  const measurePrompt = ref<CareMeasurePrompt | null>(null)
  const measurePromptRecordId = ref<string | null>(null)
  /** 打开弹窗时冻结病人/文书上下文，避免切人后用新病人 + 旧文书串号开计划 */
  const measurePromptPatient = ref<{
    patientId: string
    cureNo: string
    visitId: string | null
    sheetCode: string | null
  } | null>(null)
  const selectedMeasureCodes = ref<string[]>([])
  /** 护士可改频次；打开弹窗时用模板默认值填充 */
  const measureFreqByCode = ref<Record<string, string>>({})
  /** 仅间隔措施；本次实例生成次数快照，默认引用模板配置 */
  const measureGenerateCountByCode = ref<Record<string, number | null>>({})
  const applyingMeasures = ref(false)
  let measurePromptSession = 0

  function closeMeasurePrompt() {
    measurePromptSession += 1
    applyingMeasures.value = false
    measurePromptVisible.value = false
    measurePrompt.value = null
    measurePromptRecordId.value = null
    measurePromptPatient.value = null
    selectedMeasureCodes.value = []
    measureFreqByCode.value = {}
    measureGenerateCountByCode.value = {}
  }

  function openMeasurePromptIfAny(prompt: CareMeasurePrompt | null, recordId: string) {
    if (!prompt || !prompt.items?.length) return
    const identity = deps.editorIdentity.value
    if (!identity?.patientId || !identity.cureNo) return
    measurePromptSession += 1
    applyingMeasures.value = false
    measurePrompt.value = prompt
    measurePromptRecordId.value = recordId
    measurePromptPatient.value = {
      patientId: identity.patientId,
      cureNo: identity.cureNo,
      visitId: identity.visitId || null,
      sheetCode: deps.activeSheetCode.value || deps.formConfig.value?.code || null,
    }
    selectedMeasureCodes.value = []
    const freqs: Record<string, string> = {}
    const counts: Record<string, number | null> = {}
    for (const item of prompt.items) {
      if ((item.execType || 'patrol') !== 'patrol') continue
      const freq = item.freq?.trim() || 'ST'
      freqs[item.itemCode] = freq
      if (isIntervalMeasure({ ...item, freq })) {
        counts[item.itemCode] = item.execLimit ?? -1
      }
    }
    measureFreqByCode.value = freqs
    measureGenerateCountByCode.value = counts
    measurePromptVisible.value = true
  }

  function askMeasureConfirm(content: string): Promise<boolean> {
    return new Promise((resolve) => {
      dialog.warning({
        title: '请确认',
        content,
        positiveText: '确定',
        negativeText: '取消',
        onPositiveClick: () => resolve(true),
        onNegativeClick: () => resolve(false),
        onClose: () => resolve(false),
      })
    })
  }

  async function confirmMeasurePrompt() {
    const prompt = measurePrompt.value
    const patient = measurePromptPatient.value
    const recordId = measurePromptRecordId.value
    const session = measurePromptSession
    if (!prompt || !patient || !recordId) {
      closeMeasurePrompt()
      return
    }
    const itemByCode = new Map((prompt.items || []).map((it) => [it.itemCode, it] as const))
    const items = selectedMeasureCodes.value.map((code) => {
      const item = itemByCode.get(code)
      const patrol = (item?.execType || 'patrol') === 'patrol'
      const freq = patrol ? measureFreqByCode.value[code] || null : null
      const interval = item != null && isIntervalMeasure({ ...item, freq })
      return {
        itemCode: code,
        freq,
        generateCount: interval ? measureGenerateCountByCode.value[code] ?? null : null,
      }
    })
    const invalidCount = items.find((it) => {
      const item = itemByCode.get(it.itemCode)
      return item != null && isIntervalMeasure({ ...item, freq: it.freq }) && !validGenerateCount(it.generateCount)
    })
    if (invalidCount) {
      message.error('请选择不限次数，或输入大于等于 1 的整数')
      return
    }
    const nameByCode = new Map(
      (prompt.items || []).map((it) => [it.itemCode, it.itemName] as const),
    )
    const confirmText =
      items.length === 0
        ? '未新开措施，确定后将保留已生效措施与默认项（如风险标）。是否继续？'
        : `本次新开 ${items.length} 项措施：${items
            .map((it) => {
              const name = nameByCode.get(it.itemCode) || it.itemCode
              const freq = (it.freq || '').trim()
              if (!freq) return name
              if (freq.trim().toUpperCase() === 'ST') return `${name}（ST）`
              const count = it.generateCount == null || it.generateCount === -1
                ? '不限次数'
                : `生成 ${it.generateCount} 次`
              return `${name}（${freq}，${count}）`
            })
            .join('、')}。是否确认？`
    if (!(await askMeasureConfirm(confirmText))) return
    // 确认框等待期间若已切人关闭弹窗，勿继续提交（与「请重新归档」提示一致）
    if (
      !measurePromptVisible.value ||
      measurePromptSession !== session ||
      measurePromptRecordId.value !== recordId ||
      measurePromptPatient.value?.cureNo !== patient.cureNo
    ) {
      return
    }

    applyingMeasures.value = true
    try {
      const result = await applyCareMeasures({
        patientId: patient.patientId,
        cureNo: patient.cureNo,
        visitId: patient.visitId,
        tplCode: prompt.tplCode,
        items,
        sourceRuleCode: prompt.ruleCode,
        sourceRecordId: recordId,
        sourceSheetCode: patient.sheetCode,
        reason: prompt.reason,
      })
      if (
        !measurePromptVisible.value ||
        measurePromptSession !== session ||
        measurePromptRecordId.value !== recordId ||
        measurePromptPatient.value?.cureNo !== patient.cureNo
      ) {
        return
      }
      if (items.length === 0) {
        message.info('未新开措施；已生效措施仍保留')
      } else {
        message.success(`已处理 ${result.appliedItemCodes.length} 项措施`)
      }
      closeMeasurePrompt()
    } catch (e) {
      if (
        measurePromptVisible.value &&
        measurePromptSession === session &&
        measurePromptRecordId.value === recordId &&
        measurePromptPatient.value?.cureNo === patient.cureNo
      ) {
        message.error(e instanceof Error ? e.message : '应用措施失败')
      }
    } finally {
      if (measurePromptSession === session) applyingMeasures.value = false
    }
  }

  async function skipMeasurePrompt() {
    const session = measurePromptSession
    const ok = await askMeasureConfirm(
      '确定跳过措施勾选？已生效措施与风险标识仍会保留，本次不新开护理措施。',
    )
    if (!ok || !measurePromptVisible.value || measurePromptSession !== session) return
    closeMeasurePrompt()
    message.info('已跳过措施勾选；已生效措施与风险标识仍会保留')
  }

  return {
    measurePromptVisible,
    measurePrompt,
    selectedMeasureCodes,
    measureFreqByCode,
    measureGenerateCountByCode,
    applyingMeasures,
    closeMeasurePrompt,
    openMeasurePromptIfAny,
    confirmMeasurePrompt,
    skipMeasurePrompt,
  }
}
