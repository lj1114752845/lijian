import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ref } from 'vue'
import type { RecordData, SheetConfigData } from '@sheet/core'
import type { SheetAssessmentData } from '../../api/sheetAssessments'
import type { SheetEditorIdentity } from '../../sheet/editorIdentity'
import { persistRecordTime, useBedSheetRecordRows } from './useBedSheetRecordRows'

const mocks = vi.hoisted(() => ({
  list: vi.fn(),
  open: vi.fn(),
  submit: vi.fn(),
  lookup: vi.fn(),
  message: {
    warning: vi.fn(),
    error: vi.fn(),
    success: vi.fn(),
    info: vi.fn(),
  },
}))

vi.mock('naive-ui', () => ({ useMessage: () => mocks.message }))
vi.mock('../../api/lookup', () => ({ getSheetLookupConfig: mocks.lookup }))
vi.mock('../../api/sheetAssessments', () => ({
  listSheetAssessments: mocks.list,
  openSheetAssessment: mocks.open,
  submitSheetAssessment: mocks.submit,
}))
vi.mock('../../sheet/recordCePreview', () => ({
  resolveRecordCeDocumentForDesigner: vi.fn(() => null),
}))

function assessment(id: string, recordTime: string): SheetAssessmentData {
  return {
    id,
    sheetCode: 'RECORD',
    patientId: 'P1',
    visitId: '101',
    cureNo: 'C1',
    recordTime,
    score: 3,
    status: 2,
    signerId: 'N1',
    signerName: '护士甲',
    signTime: recordTime,
    details: {
      LEVEL: { value: 'H', text: '高危', score: 3 },
    },
  }
}

function recordData(recordTime: string | null, detailTime?: string): RecordData {
  return {
    record: {
      id: null,
      sheetCode: 'RECORD',
      patientId: 'P1',
      visitId: '101',
      recordTime,
      score: 0,
      status: 0,
    },
    details: detailTime ? { REC_TIME: { value: detailTime, text: detailTime, score: 0 } } : {},
  }
}

describe('persistRecordTime', () => {
  it('项内本地时间转为 ISO', () => {
    const local = '2026-12-03 16:12'
    expect(persistRecordTime(recordData(null, local))).toBe(new Date(2026, 11, 3, 16, 12).toISOString())
  })

  it('recordTime 已是 ISO 时保持等价瞬间', () => {
    expect(persistRecordTime(recordData('2026-12-03T08:12:00Z'))).toBe('2026-12-03T08:12:00.000Z')
  })

  it('无法解析时不发送非法 recordTime', () => {
    expect(persistRecordTime(recordData(null, '不是时间'))).toBeNull()
  })
})

describe('useBedSheetRecordRows queryRecords', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('一次列表请求带回明细与签名，不逐行 open', async () => {
    const from = Date.parse('2026-03-01T00:00:00Z')
    const to = Date.parse('2026-03-03T23:59:59Z')
    mocks.list.mockResolvedValue([
      assessment('OLD', '2026-03-01T08:00:00Z'),
      assessment('NEW', '2026-03-02T08:00:00Z'),
    ])
    type Deps = Parameters<typeof useBedSheetRecordRows>[0]
    const tableRows = ref<RecordData[]>([])
    const editorIdentity = ref<SheetEditorIdentity | null>(null)
    const { queryRecords } = useBedSheetRecordRows({
      tableRef: ref(null) as Deps['tableRef'],
      formConfig: ref({ code: 'RECORD', items: [] } as unknown as SheetConfigData),
      tableRows,
      tableKey: ref(0),
      recordCeBase: ref<unknown>(null),
      selectedSheetCode: ref('RECORD'),
      patientId: ref('P1'),
      cureNo: ref('C1'),
      visitId: ref('101'),
      externalParams: ref({ CureNo: 'C1' }),
      editorIdentity,
      rangeMs: ref<[number, number]>([from, to]),
      loading: ref(false),
      saving: ref(false),
    })

    await queryRecords({ silent: true })

    expect(mocks.list).toHaveBeenCalledTimes(1)
    expect(mocks.list).toHaveBeenCalledWith({
      cureNo: 'C1',
      sheetCode: 'RECORD',
      from: new Date(from).toISOString(),
      to: new Date(to).toISOString(),
      includeDetails: true,
      scope: 'RECORD',
    })
    expect(mocks.open).not.toHaveBeenCalled()
    expect(mocks.lookup).not.toHaveBeenCalled()
    expect(tableRows.value.map((row) => row.record.id)).toEqual(['NEW', 'OLD'])
    expect(tableRows.value[0].details.LEVEL).toMatchObject({ value: 'H', text: '高危', score: 3 })
    expect(tableRows.value[0].record).toMatchObject({
      patientId: 'P1',
      visitId: '101',
      signerId: 'N1',
      signerName: '护士甲',
      signTime: '2026-03-02T08:00:00Z',
    })
    expect(editorIdentity.value).toMatchObject({ patientId: 'P1', visitId: '101', cureNo: 'C1' })
  })
})
