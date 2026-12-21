import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ref, shallowRef } from 'vue'
import type { RecordData, SheetConfigData } from '@sheet/core'
import { useAssessPersistence } from './useAssessPersistence'

const mocks = vi.hoisted(() => ({
  saveDraft: vi.fn(),
  submit: vi.fn(),
  warning: vi.fn(),
  success: vi.fn(),
  error: vi.fn(),
}))

vi.mock('naive-ui', () => ({
  useMessage: () => ({ warning: mocks.warning, success: mocks.success, error: mocks.error }),
}))

vi.mock('../../api/sheetAssessments', () => ({
  saveSheetAssessmentDraft: mocks.saveDraft,
  submitSheetAssessment: mocks.submit,
}))

const editorIdentity = {
  patientId: 'P_OLD',
  visitId: 'V_OLD',
  cureNo: 'C_OLD',
  externalParams: { CureNo: 'C_OLD', PatientName: '旧病人' },
}

function makeRecord(): RecordData {
  return {
    record: {
      id: null,
      sheetCode: 'ASSESS_FORM',
      patientId: 'ENGINE_PATIENT',
      visitId: 'ENGINE_VISIT',
      status: 0,
      score: 12,
      recordTime: null,
      submitTime: null,
      signerId: null,
      signerName: null,
      signTime: null,
    },
    details: { ITEM: { value: 'filled', text: 'filled', score: 12 } },
  } as RecordData
}

function makeDeps() {
  const data = makeRecord()
  const exportJSON = vi.fn(async () => structuredClone(data))
  const clearChanged = vi.fn()
  const formRef = ref({
    ready: true,
    exportJSON,
    clearChanged,
    validateAll: vi.fn(async () => ({ valid: true, errors: {} })),
    engine: {
      exportJSON: vi.fn(() => structuredClone(data)),
      clearChanged,
      validateAll: vi.fn(async () => ({ valid: true, errors: {} })),
      setFieldValue: vi.fn(),
      getFieldValue: vi.fn(),
    },
  })
  const identity = shallowRef<typeof editorIdentity | null>({ ...editorIdentity })
  const deps = {
    formRef,
    formConfig: ref({ code: 'ASSESS_FORM', items: [{}] } as unknown as SheetConfigData),
    formRecord: ref<RecordData | null>(null),
    formKey: ref(0),
    formNotice: ref<string | null>(null),
    activeSheetCode: ref('ASSESS_FORM'),
    activeRecordId: ref<string | null>(null),
    editorIdentity: identity,
    // 模拟外部病人已切换；取消切换后这些页面 ref 与旧编辑器不同。
    patientId: ref('P_NEW'),
    cureNo: ref('C_NEW'),
    visitId: ref('V_NEW'),
    interactionMode: ref<'edit' | 'disabled'>('edit'),
    saving: ref(false),
    leftTab: ref<'catalog' | 'history'>('catalog'),
    historySelectedId: ref<string | null>(null),
    showPrintPreview: ref(false),
    loadHistory: vi.fn(),
    openMeasurePromptIfAny: vi.fn(),
  }
  return { deps, identity, data }
}

beforeEach(() => {
  vi.clearAllMocks()
  mocks.saveDraft.mockResolvedValue({ id: 'draft-1' })
  mocks.submit.mockResolvedValue({ id: 'archive-1' })
})

describe('useAssessPersistence 病人身份快照', () => {
  it('取消切人后暂存仍使用打开编辑器时的 patientId/visitId/cureNo', async () => {
    const { deps } = makeDeps()
    const persistence = useAssessPersistence(deps)

    await persistence.saveDraft()

    expect(mocks.saveDraft).toHaveBeenCalledWith(
      expect.objectContaining({
        patientId: 'P_OLD',
        visitId: 'V_OLD',
        cureNo: 'C_OLD',
      }),
    )
    expect(deps.formRecord.value?.record.patientId).toBe('P_OLD')
    expect(deps.formRecord.value?.record.visitId).toBe('V_OLD')
  })

  it('取消切人后归档仍使用打开编辑器时的病人身份', async () => {
    const { deps } = makeDeps()
    const persistence = useAssessPersistence(deps)

    await persistence.saveArchive()

    expect(mocks.submit).toHaveBeenCalledWith(
      expect.objectContaining({
        patientId: 'P_OLD',
        visitId: 'V_OLD',
        cureNo: 'C_OLD',
      }),
    )
  })

  it('缺少编辑器身份快照时不得借用当前页面病人身份保存', async () => {
    const { deps, identity } = makeDeps()
    identity.value = null
    const persistence = useAssessPersistence(deps)

    await persistence.saveDraft()
    await persistence.saveArchive()

    expect(mocks.saveDraft).not.toHaveBeenCalled()
    expect(mocks.submit).not.toHaveBeenCalled()
  })

  it('预览/重挂载快照也使用编辑器固定的病人身份', async () => {
    const { deps } = makeDeps()
    const persistence = useAssessPersistence(deps)

    const snapshot = await persistence.captureFormRecord()

    expect(snapshot?.record.patientId).toBe('P_OLD')
    expect(snapshot?.record.visitId).toBe('V_OLD')
  })
})
