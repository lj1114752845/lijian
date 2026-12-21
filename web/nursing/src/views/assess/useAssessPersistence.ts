/**
 * 护评文书暂存/归档：导出载荷、details/subSheets 映射、落库后清脏标记。
 */
import type { Ref } from 'vue'
import { useMessage } from 'naive-ui'
import type { RecordData, SheetConfigData } from '@sheet/core'
import {
  saveSheetAssessmentDraft,
  submitSheetAssessment,
  type SheetAssessmentChildRecord,
} from '../../api/sheetAssessments'
import type { CareMeasurePrompt } from '../../api/careMeasures'
import type { SheetEditorIdentity } from '../../sheet/editorIdentity'

type FormApi = {
  ready?: boolean
  engine?: {
    exportJSON: (options?: { changedOnly?: boolean }) => RecordData
    clearChanged: () => void
    validateAll: () => Promise<{ valid: boolean; errors: Record<string, string[]> }>
    setFieldValue: (
      fieldCode: string,
      value: string | null,
      text?: string | null,
      additionalText?: string | null,
    ) => Promise<void>
    getFieldValue: (fieldCode: string) => {
      value: string | null
      text: string | null
      additionalText: string | null
      score: number
    }
  }
  exportJSON?: (options?: { changedOnly?: boolean }) => Promise<RecordData>
  validateAll?: () => Promise<{ valid: boolean; errors: Record<string, string[]> }>
  clearChanged?: () => void
}

export function useAssessPersistence(deps: {
  formRef: Ref<FormApi | null>
  formConfig: Ref<SheetConfigData | null>
  formRecord: Ref<RecordData | null>
  formKey: Ref<number>
  formNotice: Ref<string | null>
  activeSheetCode: Ref<string>
  activeRecordId: Ref<string | null>
  /** 打开编辑器时冻结；不得随页面病人切换改写 */
  editorIdentity: Ref<SheetEditorIdentity | null>
  interactionMode: Ref<'edit' | 'disabled'>
  saving: Ref<boolean>
  leftTab: Ref<'catalog' | 'history'>
  historySelectedId: Ref<string | null>
  showPrintPreview: Ref<boolean>
  loadHistory: () => void | Promise<void>
  openMeasurePromptIfAny: (prompt: CareMeasurePrompt | null, recordId: string) => void
}) {
  const message = useMessage()
  let saveSeq = 0

  type EditorSaveContext = {
    identity: SheetEditorIdentity
    config: SheetConfigData
    sheetCode: string
    recordId: string | null
  }

  function getSaveContext(): EditorSaveContext | null {
    const identity = deps.editorIdentity.value
    const config = deps.formConfig.value
    if (!identity || !config) return null
    return {
      identity,
      config,
      sheetCode: deps.activeSheetCode.value || config.code,
      recordId: deps.activeRecordId.value,
    }
  }

  function isCurrentEditor(context: EditorSaveContext): boolean {
    return deps.editorIdentity.value === context.identity && deps.formConfig.value === context.config
  }

  async function exportPayload(): Promise<RecordData | null> {
    // 新建直接全量导出，避免 changedOnly 在首次 clearChanged 前告警；已有草稿才增量。
    const api = deps.formRef.value
    if (!api?.exportJSON) return null
    return deps.activeRecordId.value
      ? await api.exportJSON({ changedOnly: true })
      : await api.exportJSON()
  }

  /** 全量快照：预览/归档 remount 前必须带上，否则 createData 丢已填值（含评估日期）。
   * subSheets 必须保留：预览实例按 id 预载子行（未落库行不 400，已改行不回退库值）。 */
  async function captureFormRecord(
    overrides?: Partial<RecordData['record']> & { id?: string | number | null; status?: number | null },
  ): Promise<RecordData | null> {
    const api = deps.formRef.value
    const full = api?.exportJSON
      ? await api.exportJSON()
      : deps.formRecord.value
        ? { ...deps.formRecord.value }
        : null
    if (!full) return null
    const identity = deps.editorIdentity.value
    return {
      record: {
        ...full.record,
        ...(identity
          ? { patientId: identity.patientId, visitId: identity.visitId || null }
          : {}),
        ...(overrides ?? {}),
      } as RecordData['record'],
      details: { ...full.details },
      ...(full.subSheets ? { subSheets: full.subSheets } : {}),
    }
  }

  /** 业务落库成功后清会话脏标记 */
  function markSheetPersisted(): void {
    deps.formRef.value?.clearChanged?.()
    deps.formRef.value?.engine?.clearChanged?.()
  }

  function toDetails(data: RecordData) {
    const details: Record<
      string,
      {
        value?: string | null
        text?: string | null
        additionalText?: string | null
        score?: number | null
        mappingCode?: string | null
      }
    > = {}
    for (const [code, cell] of Object.entries(data.details || {})) {
      details[code] = {
        value: cell.value ?? null,
        text: cell.text ?? null,
        additionalText: cell.additionalText ?? null,
        score: cell.score ?? null,
        mappingCode: cell.mappingCode ?? null,
      }
    }
    return details
  }

  /** composeExport 的 subSheets → 评估 API 子行载荷 */
  function toSubSheets(data: RecordData): Record<string, SheetAssessmentChildRecord[]> | undefined {
    const subs = data.subSheets
    if (!subs) return undefined
    const out: Record<string, SheetAssessmentChildRecord[]> = {}
    for (const [itemCode, rows] of Object.entries(subs)) {
      const list: SheetAssessmentChildRecord[] = []
      for (const row of rows ?? []) {
        const id = String(row.record?.id ?? '').trim()
        const sheetCode = String(row.record?.sheetCode ?? '').trim()
        if (!id || !sheetCode) continue
        list.push({
          id,
          sheetCode,
          score: row.record?.score ?? null,
          details: toDetails(row),
          detailsMerge: false,
        })
      }
      if (list.length) out[itemCode] = list
    }
    return Object.keys(out).length ? out : undefined
  }

  function clearFormNotice() {
    deps.formNotice.value = null
  }

  function showFormNotice(text: string) {
    deps.formNotice.value = text.trim() || '请填写必填项'
  }

  async function ensureValidForSubmit(): Promise<boolean> {
    // 必须用 Form.validateAll（含 TableSheet 表内列必填）；禁止回退 engine.validateAll
    const validate = deps.formRef.value?.validateAll
    if (!validate) {
      showFormNotice('文书未就绪，无法校验必填项')
      return false
    }
    const result = await validate()
    if (result.valid) {
      clearFormNotice()
      return true
    }
    const first = Object.values(result.errors).flat().find((m) => m.trim().length > 0)
    showFormNotice(first || '请填写必填项')
    return false
  }

  async function saveDraft() {
    const context = getSaveContext()
    if (!context) {
      message.warning('请先新建一份文书')
      return
    }
    if (!context.identity.patientId || !context.identity.cureNo) {
      message.warning('缺少病人信息')
      return
    }
    if (deps.interactionMode.value !== 'edit') {
      message.warning('已归档评估单不可修改')
      return
    }
    const data = await exportPayload()
    if (!data) {
      message.warning('请先新建一份文书')
      return
    }
    // 导出等待期间已打开另一份文书/切人成功时，不得把旧数据写进新编辑器。
    if (!isCurrentEditor(context)) return
    const seq = ++saveSeq
    deps.saving.value = true
    try {
      const res = await saveSheetAssessmentDraft({
        id: context.recordId,
        sheetCode: context.sheetCode,
        patientId: context.identity.patientId,
        cureNo: context.identity.cureNo,
        visitId: context.identity.visitId || null,
        score: data.record.score ?? null,
        details: toDetails(data),
        // 已有草稿 id：增量合并；新建插入忽略此标志，payload 为引擎强制全量
        detailsMerge: Boolean(context.recordId),
        subSheets: toSubSheets(data),
      })
      if (!isCurrentEditor(context)) return
      // 全量快照（勿用 changedOnly 的 data.details，二次暂存会丢未改字段如评估日期）
      const snapshot =
        (await captureFormRecord({
          id: res.id as unknown as number,
          sheetCode: context.sheetCode,
          status: 1,
        })) ?? {
          record: {
            ...(data.record as RecordData['record']),
            id: res.id as unknown as number,
            sheetCode: context.sheetCode,
            patientId: context.identity.patientId,
            visitId: context.identity.visitId || null,
            status: 1,
          },
          details: data.details,
        }
      if (!isCurrentEditor(context)) return
      deps.activeRecordId.value = res.id
      deps.formRecord.value = snapshot
      message.success('已暂存草稿')
      markSheetPersisted()
      void deps.loadHistory()
    } catch (e) {
      if (isCurrentEditor(context)) message.error(e instanceof Error ? e.message : '暂存失败')
    } finally {
      if (seq === saveSeq) deps.saving.value = false
    }
  }

  async function saveArchive() {
    const context = getSaveContext()
    if (!context) {
      message.warning('请先新建一份文书')
      return
    }
    if (!context.identity.patientId || !context.identity.cureNo) {
      message.warning('缺少病人信息')
      return
    }
    if (deps.interactionMode.value !== 'edit') {
      message.warning('已归档评估单不可修改')
      return
    }
    if (!(await ensureValidForSubmit())) return
    if (!isCurrentEditor(context)) return
    const data = await exportPayload()
    if (!data) {
      message.warning('请先新建一份文书')
      return
    }
    if (!isCurrentEditor(context)) return
    const seq = ++saveSeq
    deps.saving.value = true
    try {
      const res = await submitSheetAssessment({
        id: context.recordId,
        sheetCode: context.sheetCode,
        patientId: context.identity.patientId,
        cureNo: context.identity.cureNo,
        visitId: context.identity.visitId || null,
        score: data.record.score ?? null,
        details: toDetails(data),
        detailsMerge: Boolean(context.recordId),
        subSheets: toSubSheets(data),
      })
      if (!isCurrentEditor(context)) return
      // 先挂全量底稿再切只读 remount，否则 createData 空表丢掉评估日期等
      const snapshot =
        (await captureFormRecord({
          id: res.id as unknown as number,
          sheetCode: context.sheetCode,
          status: 2,
        })) ?? {
          record: {
            ...(data.record as RecordData['record']),
            id: res.id as unknown as number,
            sheetCode: context.sheetCode,
            patientId: context.identity.patientId,
            visitId: context.identity.visitId || null,
            status: 2,
          },
          details: data.details,
        }
      if (!isCurrentEditor(context)) return
      deps.activeRecordId.value = res.id
      deps.historySelectedId.value = res.id
      deps.formRecord.value = snapshot
      deps.interactionMode.value = 'disabled'
      deps.showPrintPreview.value = false
      // 与历史打开已归档一致：全量底稿已就位后再 remount（填写态软切只读样式会对不齐）
      deps.formKey.value += 1
      clearFormNotice()
      message.success('已保存归档')
      const ruleFails = res.ruleRunFailures?.filter((f) => f?.message?.trim()) ?? []
      if (ruleFails.length > 0) {
        const tip = ruleFails
          .slice(0, 3)
          .map((f) => (f.ruleCode ? `${f.ruleCode}：${f.message}` : f.message))
          .join('；')
        message.warning(
          `文书已归档，但规则部分未生效：${tip}${ruleFails.length > 3 ? '…' : ''}`,
        )
      }
      markSheetPersisted()
      deps.leftTab.value = 'history'
      void deps.loadHistory()
      deps.openMeasurePromptIfAny(res.measurePrompt ?? null, res.id)
    } catch (e) {
      if (isCurrentEditor(context)) message.error(e instanceof Error ? e.message : '保存失败')
    } finally {
      if (seq === saveSeq) deps.saving.value = false
    }
  }

  return {
    exportPayload,
    captureFormRecord,
    markSheetPersisted,
    toDetails,
    toSubSheets,
    clearFormNotice,
    ensureValidForSubmit,
    saveDraft,
    saveArchive,
  }
}
