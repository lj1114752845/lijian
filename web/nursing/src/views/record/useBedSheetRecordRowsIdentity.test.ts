import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ref, shallowRef } from 'vue'
import type { RecordData, SheetConfigData } from '@sheet/core'
import type { SheetAssessmentData } from '../../api/sheetAssessments'
import { useBedSheetRecordRows } from './useBedSheetRecordRows'

const mocks = vi.hoisted(() => ({
  list: vi.fn(),
  submit: vi.fn(),
  getConfig: vi.fn(),
  warning: vi.fn(),
  success: vi.fn(),
  error: vi.fn(),
  info: vi.fn(),
}))

vi.mock('naive-ui', () => ({
  useMessage: () => ({
    warning: mocks.warning,
    success: mocks.success,
    error: mocks.error,
    info: mocks.info,
  }),
}))

vi.mock('../../api/sheetAssessments', () => ({
  listSheetAssessments: mocks.list,
  submitSheetAssessment: mocks.submit,
}))

vi.mock('../../api/lookup', () => ({ getSheetLookupConfig: mocks.getConfig }))
vi.mock('../../sheet/recordCePreview', () => ({
  resolveRecordCeDocumentForDesigner: vi.fn(() => ({ main: [] })),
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
      sheetCode: 'NURSE_RECORD',
      patientId: 'P_OLD',
      visitId: 'V_OLD',
      status: 0,
      score: 0,
      recordTime: null,
      submitTime: null,
      signerId: null,
      signerName: null,
      signTime: null,
    },
    details: { ITEM: { value: 'filled', text: 'filled', score: 0 } },
  } as RecordData
}

function makeDeps() {
  const data = makeRecord()
  const engine = {
    clearChanged: vi.fn(),
    exportJSON: vi.fn(() => structuredClone(data)),
    getSheet: vi.fn(() => ({ record: { id: null as number | null, status: 0 as 0 | 1 | 2 } })),
  }
  const tableRef = ref({
    addRow: vi.fn(async (record?: RecordData | null) => record ?? structuredClone(data)),
    removeRow: vi.fn(),
    exportRows: vi.fn(() => [structuredClone(data)]),
    validateAll: vi.fn(async () => true),
    tableRows: [{ key: 'row-1', engine, status: 0 as const }],
  })
  const identity = shallowRef<typeof editorIdentity | null>({ ...editorIdentity })
  const deps = {
    tableRef,
    formConfig: ref({ code: 'NURSE_RECORD', items: [{}] } as unknown as SheetConfigData),
    tableRows: ref<RecordData[]>([]),
    tableKey: ref(0),
    recordCeBase: shallowRef<unknown>(null),
    selectedSheetCode: ref('NURSE_RECORD'),
    editorIdentity: identity,
    // 模拟外部病人已切换；取消切换后不得把这些新身份写入旧表格行。
    patientId: ref('P_NEW'),
    cureNo: ref('C_NEW'),
    visitId: ref('V_NEW'),
    externalParams: ref<Record<string, unknown>>({ CureNo: 'C_NEW', PatientName: '新病人' }),
    rangeMs: ref<[number, number] | null>(null),
    loading: ref(false),
    saving: ref(false),
    onPreviewKeyBump: vi.fn(),
  }
  return { deps, identity }
}

beforeEach(() => {
  vi.clearAllMocks()
  mocks.list.mockResolvedValue([])
  mocks.submit.mockResolvedValue({ id: 'archive-1' })
})

describe('useBedSheetRecordRows 病人身份快照', () => {
  it('取消切人后归档与刷新仍使用旧表格打开时的病人身份', async () => {
    const { deps } = makeDeps()
    const rows = useBedSheetRecordRows(deps)

    await rows.onSave()

    expect(mocks.submit).toHaveBeenCalledWith(
      expect.objectContaining({
        patientId: 'P_OLD',
        visitId: 'V_OLD',
        cureNo: 'C_OLD',
      }),
    )
    expect(mocks.list).toHaveBeenCalledWith(expect.objectContaining({ cureNo: 'C_OLD' }))
    expect(mocks.list).not.toHaveBeenCalledWith(expect.objectContaining({ cureNo: 'C_NEW' }))
  })

  it('取消切人后克隆行仍继承旧表格的病人身份', async () => {
    const { deps } = makeDeps()
    const rows = useBedSheetRecordRows(deps)

    await rows.onCloneRow('row-1')

    expect(deps.tableRef.value?.addRow).toHaveBeenCalledWith(
      expect.objectContaining({
        record: expect.objectContaining({ patientId: 'P_OLD', visitId: 'V_OLD' }),
      }),
    )
  })

  it('缺少表格身份快照时不得借用当前页面病人身份归档', async () => {
    const { deps, identity } = makeDeps()
    identity.value = null
    const rows = useBedSheetRecordRows(deps)

    await rows.onSave()

    expect(mocks.submit).not.toHaveBeenCalled()
  })

  it('查询开始后固定身份，页面切人不会改写查询结果所属快照', async () => {
    const { deps, identity } = makeDeps()
    identity.value = null
    deps.patientId.value = 'P_OLD'
    deps.visitId.value = 'V_OLD'
    deps.cureNo.value = 'C_OLD'
    deps.externalParams.value = { CureNo: 'C_OLD', PatientName: '旧病人' }
    let resolveList!: (value: SheetAssessmentData[]) => void
    mocks.list.mockReturnValue(new Promise((resolve) => { resolveList = resolve }))
    const rows = useBedSheetRecordRows(deps)

    const pending = rows.queryRecords({ silent: true })
    await vi.waitFor(() => expect(mocks.list).toHaveBeenCalled())
    deps.patientId.value = 'P_NEW'
    deps.visitId.value = 'V_NEW'
    deps.cureNo.value = 'C_NEW'
    resolveList([{
      id: 'record-1',
      sheetCode: 'NURSE_RECORD',
      patientId: 'P_OLD',
      visitId: 'V_OLD',
      cureNo: 'C_OLD',
      status: 2,
      score: 0,
      details: {},
    }])
    await pending

    expect(deps.editorIdentity.value).toEqual(editorIdentity)
    expect(deps.tableRows.value[0]?.record.patientId).toBe('P_OLD')
  })
})
