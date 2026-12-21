/**
 * 护评文书页的上下文契约（页面 → 左栏面板）。
 * 只暴露左栏需要的字段，避免把整页状态透传成全局仓库。
 */
import type { Ref } from 'vue'
import type { SheetLookup } from '../../api/lookup'
import type { SheetAssessmentSummary } from '../../api/sheetAssessments'
import type { RecordData, SheetConfigData } from '@sheet/core'
import type { CeSheetFormHost } from '@sheet/ce-gui'

export interface AssessCatalogGroup {
  key: string
  name: string
  sheets: SheetLookup[]
}

export interface AssessEditorCtx {
  formConfig: Ref<SheetConfigData | null>
  formDocument: Ref<unknown>
  formRecord: Ref<RecordData | null>
  formKey: Ref<number>
  formRef: Ref<unknown>
  formRenderError: Ref<string | null>
  formNotice: Ref<string | null>
  clearFormNotice: () => void
  interactionMode: Ref<'edit' | 'disabled'>
  activeRecordId: Ref<string | null>
  sheetHasScores: Ref<boolean>
  liveScore: Ref<number | null>
  editorLoading: Ref<boolean>
  saving: Ref<boolean>
  patientId: Ref<string>
  visitId: Ref<string>
  operator: Ref<{ code?: string | null; name?: string | null }>
  externalParams: Ref<Record<string, unknown>>
  host: CeSheetFormHost
  ceEditorOptions: Ref<Record<string, unknown>>
  openPrintPreview: () => void
  saveDraft: () => void | Promise<void>
  saveArchive: () => void | Promise<void>
  onScoreChange: (score: number | null) => void
}

export interface AssessPreviewCtx {
  showPrintPreview: Ref<boolean>
  formConfig: Ref<SheetConfigData | null>
  printPreviewLoading: Ref<boolean>
  printPreviewReady: Ref<boolean>
  printPreviewMountable: Ref<boolean>
  printPreviewKey: Ref<number>
  printPreviewDocument: Ref<unknown>
  printPreviewRecord: Ref<RecordData | null>
  patientId: Ref<string>
  visitId: Ref<string>
  operator: Ref<{ code?: string | null; name?: string | null }>
  externalParams: Ref<Record<string, unknown>>
  host: CeSheetFormHost
  ceEditorOptions: Ref<Record<string, unknown>>
  onPrintPreviewReady: () => void
}

export interface AssessCatalogCtx {
  cureNo: Ref<string>
  treeLoading: Ref<boolean>
  expandedCats: Ref<string[]>
  catalogKeyword: Ref<string>
  filteredCatalogGroups: Ref<AssessCatalogGroup[]>
  leftTab: Ref<'catalog' | 'history'>
  historyLoading: Ref<boolean>
  historySelectedId: Ref<string | null>
  historyKeyword: Ref<string>
  filteredHistoryList: Ref<SheetAssessmentSummary[]>
  draftCount: Ref<number>
  /** 新建评估（选中某份文书） */
  startNew: (sheetCode: string) => void | Promise<void>
  setLeftTab: (tab: 'catalog' | 'history') => void
  confirmDeleteDraft: (row: SheetAssessmentSummary) => void
  openHistoryRow: (row: SheetAssessmentSummary) => void | Promise<void>
}
