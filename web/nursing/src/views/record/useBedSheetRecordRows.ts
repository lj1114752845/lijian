/**
 * 护理记录表格行：查询、增删克隆、归档保存。
 */
import type { Ref } from 'vue'
import { useMessage } from 'naive-ui'
import type { RecordData, SheetConfigData } from '@sheet/core'
import { getSheetLookupConfig } from '../../api/lookup'
import {
  listSheetAssessments,
  submitSheetAssessment,
  type SheetAssessmentData,
} from '../../api/sheetAssessments'
import { resolveRecordCeDocumentForDesigner } from '../../sheet/recordCePreview'
import {
  captureSheetEditorIdentity,
  type SheetEditorIdentity,
} from '../../sheet/editorIdentity'

type TableApi = {
  addRow: (record?: RecordData | null) => Promise<RecordData>
  removeRow: (rowKeyOrIndex: string | number) => void
  exportRows: (options?: { changedOnly?: boolean }) => RecordData[]
  validateAll: () => Promise<boolean>
  tableRows: Array<{
    key: string
    engine: {
      clearChanged: () => void
      exportJSON: (options?: { changedOnly?: boolean }) => RecordData
      saveDraft?: () => void
      getSheet?: () => { record: { id: number | null; status: 0 | 1 | 2 } } | null
    }
    status: 0 | 1 | 2
  }>
}

export function toDetails(data: RecordData) {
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

export function assessmentToRecord(rec: SheetAssessmentData): RecordData {
  return {
    record: {
      id: rec.id as unknown as number,
      sheetCode: rec.sheetCode,
      patientId: rec.patientId,
      visitId: rec.visitId,
      recordTime: rec.recordTime,
      submitTime: rec.submitTime,
      score: rec.score,
      status: rec.status,
      signerId: rec.signerId,
      signerName: rec.signerName,
      signTime: rec.signTime,
    },
    details: rec.details as RecordData['details'],
  }
}

function rowBizTime(r: RecordData): number {
  const t = r.record.recordTime || ''
  const ms = Date.parse(t)
  return Number.isFinite(ms) ? ms : 0
}

function toInstant(raw: unknown): string | null {
  const text = String(raw ?? '').trim()
  if (!text) return null
  const ms = Date.parse(text)
  return Number.isFinite(ms) ? new Date(ms).toISOString() : null
}

/** 后端 recordTime 为 Instant，仅接受 ISO-8601；项内时间可能是 `YYYY-MM-DD HH:mm` 显示格式。 */
export function persistRecordTime(data: RecordData): string | null {
  const fromRecord = toInstant(data.record.recordTime)
  if (fromRecord) return fromRecord
  return toInstant(data.details?.REC_TIME?.value)
}

export function useBedSheetRecordRows(deps: {
  tableRef: Ref<TableApi | null>
  formConfig: Ref<SheetConfigData | null>
  tableRows: Ref<RecordData[]>
  tableKey: Ref<number>
  recordCeBase: Ref<unknown>
  selectedSheetCode: Ref<string>
  patientId: Ref<string>
  cureNo: Ref<string>
  visitId: Ref<string>
  externalParams: Ref<Record<string, unknown>>
  /** 表格打开时冻结；取消外部切人时保持不变 */
  editorIdentity: Ref<SheetEditorIdentity | null>
  rangeMs: Ref<[number, number] | null>
  loading: Ref<boolean>
  saving: Ref<boolean>
  onPreviewKeyBump?: () => void
}) {
  const message = useMessage()
  let querySeq = 0
  let saveSeq = 0

  function bumpKeys() {
    deps.tableKey.value += 1
    deps.onPreviewKeyBump?.()
  }

  /** 切人/换表确认后清空旧表格，并使仍在途的查询/保存失效。 */
  function resetEditor() {
    querySeq += 1
    saveSeq += 1
    deps.tableRows.value = []
    deps.editorIdentity.value = null
    deps.loading.value = false
    deps.saving.value = false
    bumpKeys()
  }

  function cloneAsNewRow(src: RecordData, identity: SheetEditorIdentity): RecordData {
    return {
      record: {
        sheetCode: src.record.sheetCode || deps.formConfig.value?.code || deps.selectedSheetCode.value,
        patientId: identity.patientId,
        visitId: identity.visitId || null,
        score: src.record.score ?? null,
        status: 0,
        recordTime: null,
        submitTime: null,
        signerId: null,
        signerName: null,
        signTime: null,
      },
      details: structuredClone(src.details || {}),
    }
  }

  /** 按病人 + 文书 + 时间范围拉已有行。silent：选人/换表自动查时不弹成功提示。 */
  async function queryRecords(opts?: { silent?: boolean; identity?: SheetEditorIdentity }) {
    const seq = ++querySeq
    const silent = Boolean(opts?.silent)
    const code = deps.selectedSheetCode.value.trim()
    const identity =
      opts?.identity ??
      captureSheetEditorIdentity({
        patientId: deps.patientId.value,
        visitId: deps.visitId.value,
        cureNo: deps.cureNo.value,
        externalParams: deps.externalParams.value,
      })
    const range = deps.rangeMs.value ? [...deps.rangeMs.value] : null
    if (!code) {
      if (!silent) message.warning('请选择文书')
      return
    }
    if (!identity.cureNo) {
      if (!silent) message.warning('缺少病人诊疗号')
      return
    }
    deps.loading.value = true
    try {
      if (!deps.formConfig.value || deps.formConfig.value.code !== code) {
        const cfg = await getSheetLookupConfig(code)
        if (seq !== querySeq) return
        if (!cfg?.items?.length) {
          message.error('文书模板无表单项')
          deps.formConfig.value = null
          deps.recordCeBase.value = null
          deps.tableRows.value = []
          deps.editorIdentity.value = null
          bumpKeys()
          return
        }
        deps.formConfig.value = cfg as unknown as SheetConfigData
        deps.recordCeBase.value = resolveRecordCeDocumentForDesigner(
          cfg.recordCeDocument,
          cfg.name,
          cfg.items,
        )
      }

      const fromIso = range ? new Date(range[0]).toISOString() : undefined
      const toIso = range ? new Date(range[1]).toISOString() : undefined
      const rows = await listSheetAssessments({
        cureNo: identity.cureNo,
        sheetCode: code,
        from: fromIso,
        to: toIso,
        includeDetails: true,
        // 护理记录历史：只取记录可见文书，且不受评估隐藏影响
        scope: 'RECORD',
      })
      // 多 watch+SSE 交织：过期响应丢弃，避免旧查询覆盖表格
      if (seq !== querySeq) return
      deps.editorIdentity.value = identity
      // 列表已一次返回 details_json 与签名，不再逐行 open；逆序让新记录在上。
      deps.tableRows.value = rows
        .map(assessmentToRecord)
        .sort((a, b) => {
          const d = rowBizTime(b) - rowBizTime(a)
          if (d !== 0) return d
          return String(b.record.id ?? '').localeCompare(String(a.record.id ?? ''))
        })
      bumpKeys()
      if (!silent) message.success(`已加载 ${deps.tableRows.value.length} 行`)
    } catch (e) {
      if (seq !== querySeq) return
      message.error(e instanceof Error ? e.message : '查询失败')
    } finally {
      if (seq === querySeq) deps.loading.value = false
    }
  }

  /** 是否有未保存内容：无库 id 的新增行，或已修改未保存单元格（已归档行除外）。判据与 onSave 一致。 */
  function hasUnsavedRows(): boolean {
    const rows = deps.tableRef.value?.tableRows
    if (!rows?.length) return false
    for (const row of rows) {
      const full = row.engine.exportJSON()
      if (full.record.status === 2) continue
      const id = full.record.id != null ? String(full.record.id).trim() : ''
      if (!id) return true
      if (Object.keys(row.engine.exportJSON({ changedOnly: true }).details || {}).length > 0) {
        return true
      }
    }
    return false
  }

  async function onAddRow() {
    const identity = deps.editorIdentity.value
    if (!deps.formConfig.value || !identity?.patientId || !identity.cureNo) {
      message.warning('请先选择病人并查询文书')
      return
    }
    try {
      await deps.tableRef.value?.addRow()
    } catch (e) {
      message.error(e instanceof Error ? e.message : '新增失败')
    }
  }

  async function onCloneRow(rowKey: string) {
    const identity = deps.editorIdentity.value
    if (!deps.tableRef.value || !identity?.patientId || !identity.cureNo) return
    const rows = deps.tableRef.value.exportRows()
    const idx = deps.tableRef.value.tableRows.findIndex((r) => r.key === rowKey)
    if (idx < 0 || !rows[idx]) {
      message.warning('该行无效')
      return
    }
    try {
      await deps.tableRef.value.addRow(cloneAsNewRow(rows[idx], identity))
      message.success('已克隆为新行')
    } catch (e) {
      message.error(e instanceof Error ? e.message : '克隆失败')
    }
  }

  function onRemoveRow(rowKey: string, status: 0 | 1 | 2, recordId: string | number | null | undefined) {
    const hasId = recordId != null && String(recordId).trim() !== ''
    if (hasId || status === 1 || status === 2) {
      message.warning('已保存的记录暂不支持删除')
      return
    }
    deps.tableRef.value?.removeRow(rowKey)
  }

  async function onSave() {
    const identity = deps.editorIdentity.value
    const config = deps.formConfig.value
    const table = deps.tableRef.value
    if (!config || !table) {
      message.warning('请先选择文书')
      return
    }
    if (!identity?.patientId || !identity.cureNo) {
      message.warning('缺少病人信息')
      return
    }
    const sheetCode = config.code || deps.selectedSheetCode.value
    const isCurrentEditor = () =>
      deps.editorIdentity.value === identity &&
      deps.formConfig.value === config &&
      deps.tableRef.value === table
    const ok = await table.validateAll()
    if (!ok) {
      message.warning('请填写必填项，数字项只能填数字')
      return
    }
    if (!isCurrentEditor()) return
    const internals = table.tableRows
    const dirty: {
      data: RecordData
      engine: {
        clearChanged: () => void
        getSheet?: () => { record: { id: number | null; status: 0 | 1 | 2 } } | null
      }
    }[] = []
    for (const row of internals) {
      const full = row.engine.exportJSON()
      if (full.record.status === 2) continue
      const id = full.record.id != null ? String(full.record.id).trim() : ''
      const isNew = !id
      // 克隆走 importJSON 且无 id：按新建用全量 details。有库 id 才用 changedOnly。
      const data = isNew ? full : row.engine.exportJSON({ changedOnly: true })
      if (Object.keys(data.details || {}).length === 0) continue
      dirty.push({ data, engine: row.engine })
    }
    if (!dirty.length) {
      message.info('没有需要保存的变更')
      return
    }
    const seq = ++saveSeq
    deps.saving.value = true
    let saved = 0
    try {
      for (const { data, engine } of dirty) {
        if (!isCurrentEditor()) return
        const id = data.record.id != null ? String(data.record.id) : null
        const res = await submitSheetAssessment({
          id,
          sheetCode,
          patientId: identity.patientId,
          cureNo: identity.cureNo,
          visitId: identity.visitId || null,
          score: data.record.score ?? null,
          recordTime: persistRecordTime(data),
          details: toDetails(data),
          detailsMerge: Boolean(id),
        })
        const rec = engine.getSheet?.()?.record
        if (rec && res?.id) {
          const n = Number(res.id)
          rec.id = Number.isFinite(n) ? n : (rec.id as number | null)
          rec.status = 2
        }
        engine.clearChanged()
        saved += 1
      }
      if (!isCurrentEditor()) return
      message.success(`已归档 ${saved} 行`)
      // 保存成功后仍刷新旧表格身份，不能借页面当前新病人重查。
      await queryRecords({ silent: true, identity })
    } catch (e) {
      if (isCurrentEditor()) message.error(e instanceof Error ? e.message : '归档失败')
    } finally {
      if (seq === saveSeq) deps.saving.value = false
    }
  }

  return {
    queryRecords,
    resetEditor,
    hasUnsavedRows,
    onAddRow,
    onCloneRow,
    onRemoveRow,
    onSave,
  }
}
