import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ref } from 'vue'
import type { SheetConfigData } from '@sheet/core'
import type { SheetEditorIdentity } from '../../sheet/editorIdentity'
import {
  CUSTOM_MEASURE_GENERATE_COUNT,
  MEASURE_GENERATE_COUNT_UNLIMITED,
  isCustomGenerateCount,
  measureGenerateCountOptions,
  measureReplacementNotice,
  measureStateClass,
  useAssessMeasurePrompt,
} from './useAssessMeasurePrompt'

const mocks = vi.hoisted(() => ({
  apply: vi.fn(),
  warning: vi.fn(),
  success: vi.fn(),
  error: vi.fn(),
  info: vi.fn(),
}))

vi.mock('naive-ui', () => ({
  useMessage: () => ({ success: mocks.success, error: mocks.error, info: mocks.info }),
  useDialog: () => ({ warning: mocks.warning }),
}))

vi.mock('../../api/careMeasures', () => ({ applyCareMeasures: mocks.apply }))

const prompt = {
  ruleCode: 'RULE',
  tplCode: 'TPL',
  tplName: '措施模板',
  items: [{
    itemCode: 'ITEM',
    itemName: '巡视',
    freq: 'QH',
    execType: 'patrol',
    execLimit: 3,
    exists: true,
    executed: false,
    active: false,
  }],
}

function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (reason: unknown) => void
  const promise = new Promise<T>((res, rej) => {
    resolve = res
    reject = rej
  })
  return { promise, resolve, reject }
}

beforeEach(() => {
  vi.clearAllMocks()
  mocks.apply.mockResolvedValue({ appliedItemCodes: ['ITEM'] })
  mocks.warning.mockImplementation((options: { onPositiveClick?: () => void }) => options.onPositiveClick?.())
})

describe('措施执行提示', () => {
  it('为是和否映射不同的高亮样式', () => {
    expect(measureStateClass(true)).toBe('measure-state-yes')
    expect(measureStateClass(false)).toBe('measure-state-no')
  })

  it('按未执行、已执行和两者都有生成重开提示', () => {
    expect(measureReplacementNotice({ ...prompt.items[0], active: true })).toContain('取消原实例及待办')
    expect(measureReplacementNotice({ ...prompt.items[0], active: false, executed: true })).toContain('保留历史记录')
    expect(measureReplacementNotice({ ...prompt.items[0], active: true, executed: true })).toContain('保留完成记录')
  })
})

describe('措施生成次数选项', () => {
  it('只提供不限次数和自定义入口', () => {
    expect(MEASURE_GENERATE_COUNT_UNLIMITED).toBe(-1)
    expect(measureGenerateCountOptions(-1).map((option) => option.value)).toEqual([
      MEASURE_GENERATE_COUNT_UNLIMITED, CUSTOM_MEASURE_GENERATE_COUNT,
    ])
    expect(measureGenerateCountOptions(-1).map((option) => option.label)).toEqual([
      '不限次数', '自定义次数',
    ])
  })

  it('保留模板中的正整数次数作为自定义当前值', () => {
    expect(measureGenerateCountOptions(5).map((option) => option.value)).toEqual([
      MEASURE_GENERATE_COUNT_UNLIMITED, 5, CUSTOM_MEASURE_GENERATE_COUNT,
    ])
    expect(measureGenerateCountOptions(5)).toContainEqual({ label: '自定义 5 次', value: 5 })
    expect(isCustomGenerateCount(null)).toBe(true)
    expect(isCustomGenerateCount(5)).toBe(true)
    expect(isCustomGenerateCount(MEASURE_GENERATE_COUNT_UNLIMITED)).toBe(false)
  })
})

describe('useAssessMeasurePrompt 病人身份快照', () => {
  it('取消切人后打开的措施计划仍使用旧编辑器身份', async () => {
    const editorIdentity = ref({
      patientId: 'P_OLD',
      visitId: 'V_OLD',
      cureNo: 'C_OLD',
      externalParams: { CureNo: 'C_OLD' },
    })
    const measure = useAssessMeasurePrompt({
      editorIdentity,
      activeSheetCode: ref('ASSESS_FORM'),
      formConfig: ref({ code: 'ASSESS_FORM' } as unknown as SheetConfigData),
    })

    measure.openMeasurePromptIfAny(prompt, 'record-1')
    measure.selectedMeasureCodes.value = ['ITEM']
    await measure.confirmMeasurePrompt()

    expect(mocks.apply).toHaveBeenCalledWith(
      expect.objectContaining({
        patientId: 'P_OLD',
        visitId: 'V_OLD',
        cureNo: 'C_OLD',
        sourceRecordId: 'record-1',
      }),
    )
  })

  it('确认后提交勾选措施和修改后的频次', async () => {
    const measure = useAssessMeasurePrompt({
      editorIdentity: ref({
        patientId: 'P_OLD',
        visitId: 'V_OLD',
        cureNo: 'C_OLD',
        externalParams: { CureNo: 'C_OLD' },
      }),
      activeSheetCode: ref('ASSESS_FORM'),
      formConfig: ref({ code: 'ASSESS_FORM' } as unknown as SheetConfigData),
    })

    measure.openMeasurePromptIfAny(prompt, 'record-1')
    measure.selectedMeasureCodes.value = ['ITEM']
    measure.measureFreqByCode.value = { ITEM: 'QH' }
    await measure.confirmMeasurePrompt()

    expect(mocks.apply).toHaveBeenCalledWith(
      expect.objectContaining({
        items: [{ itemCode: 'ITEM', freq: 'QH', generateCount: 3 }],
      }),
    )
    expect(measure.measurePromptVisible.value).toBe(false)
  })

  it('已有措施默认不勾选并使用模板频次与次数', () => {
    const measure = useAssessMeasurePrompt({
      editorIdentity: ref({
        patientId: 'P_OLD',
        visitId: 'V_OLD',
        cureNo: 'C_OLD',
        externalParams: { CureNo: 'C_OLD' },
      }),
      activeSheetCode: ref('ASSESS_FORM'),
      formConfig: ref({ code: 'ASSESS_FORM' } as unknown as SheetConfigData),
    })
    const reassessmentPrompt = {
      ...prompt,
      items: [
        {
          ...prompt.items[0],
          active: true,
          freq: 'ST',
          execLimit: 3,
          activeFreq: 'q4h',
          activeExecLimit: 7,
        },
        { ...prompt.items[0], itemCode: 'HISTORY', active: false },
      ],
    }

    measure.openMeasurePromptIfAny(reassessmentPrompt, 'record-1')

    expect(measure.selectedMeasureCodes.value).toEqual([])
    expect(measure.measureFreqByCode.value).toEqual({ ITEM: 'ST', HISTORY: 'QH' })
    expect(measure.measureGenerateCountByCode.value).toEqual({ HISTORY: 3 })
  })

  it('生效措施按本次配置提交并提示重新开立', async () => {
    const measure = useAssessMeasurePrompt({
      editorIdentity: ref({
        patientId: 'P_OLD',
        visitId: 'V_OLD',
        cureNo: 'C_OLD',
        externalParams: { CureNo: 'C_OLD' },
      }),
      activeSheetCode: ref('ASSESS_FORM'),
      formConfig: ref({ code: 'ASSESS_FORM' } as unknown as SheetConfigData),
    })
    measure.openMeasurePromptIfAny({
      ...prompt,
      items: [{
        ...prompt.items[0],
        active: true,
        activeFreq: 'q4h',
        activeExecLimit: 7,
      }],
    }, 'record-1')
    measure.selectedMeasureCodes.value = ['ITEM']
    measure.measureFreqByCode.value = { ITEM: 'q4h' }
    measure.measureGenerateCountByCode.value = { ITEM: 2 }

    await measure.confirmMeasurePrompt()

    expect(mocks.error).not.toHaveBeenCalled()
    expect(mocks.apply).toHaveBeenCalledWith(expect.objectContaining({
      items: [{ itemCode: 'ITEM', freq: 'q4h', generateCount: 2 }],
    }))
    expect(mocks.warning).toHaveBeenCalledWith(expect.objectContaining({
      content: expect.stringContaining('本次新开 1 项措施：巡视（q4h，生成 2 次）'),
    }))
  })

  it('空确认表示不新增措施且保留已生效措施', async () => {
    mocks.apply.mockResolvedValue({ appliedItemCodes: [] })
    const measure = useAssessMeasurePrompt({
      editorIdentity: ref({
        patientId: 'P_OLD',
        visitId: 'V_OLD',
        cureNo: 'C_OLD',
        externalParams: { CureNo: 'C_OLD' },
      }),
      activeSheetCode: ref('ASSESS_FORM'),
      formConfig: ref({ code: 'ASSESS_FORM' } as unknown as SheetConfigData),
    })

    measure.openMeasurePromptIfAny(prompt, 'record-1')
    measure.selectedMeasureCodes.value = []
    await measure.confirmMeasurePrompt()

    expect(mocks.warning).toHaveBeenCalledWith(expect.objectContaining({
      content: '未新开措施，确定后将保留已生效措施与默认项（如风险标）。是否继续？',
    }))
    expect(mocks.apply).toHaveBeenCalledWith(expect.objectContaining({ items: [] }))
    expect(mocks.info).toHaveBeenCalledWith('未新开措施；已生效措施仍保留')
    expect(mocks.success).not.toHaveBeenCalled()
  })

  it('自定义次数按正整数提交', async () => {
    const measure = useAssessMeasurePrompt({
      editorIdentity: ref({
        patientId: 'P_OLD',
        visitId: 'V_OLD',
        cureNo: 'C_OLD',
        externalParams: { CureNo: 'C_OLD' },
      }),
      activeSheetCode: ref('ASSESS_FORM'),
      formConfig: ref({ code: 'ASSESS_FORM' } as unknown as SheetConfigData),
    })

    measure.openMeasurePromptIfAny(prompt, 'record-1')
    measure.selectedMeasureCodes.value = ['ITEM']
    measure.measureGenerateCountByCode.value = { ITEM: 5 }
    await measure.confirmMeasurePrompt()

    expect(mocks.apply).toHaveBeenCalledWith(expect.objectContaining({
      items: [{ itemCode: 'ITEM', freq: 'QH', generateCount: 5 }],
    }))
  })

  it('间隔次数为 0 时拦截提交', async () => {
    const measure = useAssessMeasurePrompt({
      editorIdentity: ref({
        patientId: 'P_OLD',
        visitId: 'V_OLD',
        cureNo: 'C_OLD',
        externalParams: { CureNo: 'C_OLD' },
      }),
      activeSheetCode: ref('ASSESS_FORM'),
      formConfig: ref({ code: 'ASSESS_FORM' } as unknown as SheetConfigData),
    })

    measure.openMeasurePromptIfAny(prompt, 'record-1')
    measure.selectedMeasureCodes.value = ['ITEM']
    measure.measureGenerateCountByCode.value = { ITEM: 0 }
    await measure.confirmMeasurePrompt()

    expect(mocks.error).toHaveBeenCalledWith('请选择不限次数，或输入大于等于 1 的整数')
    expect(mocks.apply).not.toHaveBeenCalled()
  })

  it('ST 不提交有效次数', async () => {
    const measure = useAssessMeasurePrompt({
      editorIdentity: ref({
        patientId: 'P_OLD',
        visitId: 'V_OLD',
        cureNo: 'C_OLD',
        externalParams: { CureNo: 'C_OLD' },
      }),
      activeSheetCode: ref('ASSESS_FORM'),
      formConfig: ref({ code: 'ASSESS_FORM' } as unknown as SheetConfigData),
    })
    const stPrompt = {
      ...prompt,
      items: [{ ...prompt.items[0], freq: 'ST', execLimit: null }],
    }

    measure.openMeasurePromptIfAny(stPrompt, 'record-1')
    measure.selectedMeasureCodes.value = ['ITEM']
    await measure.confirmMeasurePrompt()

    expect(mocks.apply).toHaveBeenCalledWith(expect.objectContaining({
      items: [{ itemCode: 'ITEM', freq: 'ST', generateCount: null }],
    }))
  })

  it('旧弹窗迟到成功不关闭新弹窗', async () => {
    const first = deferred<{ appliedItemCodes: string[] }>()
    mocks.apply.mockReturnValueOnce(first.promise)
    const measure = useAssessMeasurePrompt({
      editorIdentity: ref({
        patientId: 'P_OLD',
        visitId: 'V_OLD',
        cureNo: 'C_OLD',
        externalParams: { CureNo: 'C_OLD' },
      }),
      activeSheetCode: ref('ASSESS_FORM'),
      formConfig: ref({ code: 'ASSESS_FORM' } as unknown as SheetConfigData),
    })

    measure.openMeasurePromptIfAny(prompt, 'record-1')
    measure.selectedMeasureCodes.value = ['ITEM']
    const firstConfirm = measure.confirmMeasurePrompt()
    await vi.waitFor(() => expect(mocks.apply).toHaveBeenCalledTimes(1))

    measure.openMeasurePromptIfAny(prompt, 'record-2')
    measure.selectedMeasureCodes.value = ['ITEM']
    first.resolve({ appliedItemCodes: ['ITEM'] })
    await firstConfirm

    expect(measure.measurePromptVisible.value).toBe(true)
    expect(measure.selectedMeasureCodes.value).toEqual(['ITEM'])
    expect(measure.applyingMeasures.value).toBe(false)
    expect(mocks.success).not.toHaveBeenCalled()
    expect(mocks.info).not.toHaveBeenCalled()

    await measure.confirmMeasurePrompt()
    expect(mocks.apply).toHaveBeenNthCalledWith(
      2,
      expect.objectContaining({ sourceRecordId: 'record-2' }),
    )
    expect(measure.measurePromptVisible.value).toBe(false)
  })

  it('旧弹窗迟到失败不报错也不复位新请求状态', async () => {
    const first = deferred<{ appliedItemCodes: string[] }>()
    const second = deferred<{ appliedItemCodes: string[] }>()
    mocks.apply
      .mockReturnValueOnce(first.promise)
      .mockReturnValueOnce(second.promise)
    const measure = useAssessMeasurePrompt({
      editorIdentity: ref({
        patientId: 'P_OLD',
        visitId: 'V_OLD',
        cureNo: 'C_OLD',
        externalParams: { CureNo: 'C_OLD' },
      }),
      activeSheetCode: ref('ASSESS_FORM'),
      formConfig: ref({ code: 'ASSESS_FORM' } as unknown as SheetConfigData),
    })

    measure.openMeasurePromptIfAny(prompt, 'record-1')
    measure.selectedMeasureCodes.value = ['ITEM']
    const firstConfirm = measure.confirmMeasurePrompt()
    await vi.waitFor(() => expect(mocks.apply).toHaveBeenCalledTimes(1))

    measure.openMeasurePromptIfAny(prompt, 'record-2')
    measure.selectedMeasureCodes.value = ['ITEM']
    const secondConfirm = measure.confirmMeasurePrompt()
    await vi.waitFor(() => expect(mocks.apply).toHaveBeenCalledTimes(2))
    expect(measure.applyingMeasures.value).toBe(true)

    first.reject(new Error('旧请求失败'))
    await firstConfirm
    expect(measure.measurePromptVisible.value).toBe(true)
    expect(measure.applyingMeasures.value).toBe(true)
    expect(mocks.error).not.toHaveBeenCalled()

    second.resolve({ appliedItemCodes: ['ITEM'] })
    await secondConfirm
    expect(mocks.apply).toHaveBeenNthCalledWith(
      2,
      expect.objectContaining({ sourceRecordId: 'record-2' }),
    )
    expect(measure.measurePromptVisible.value).toBe(false)
    expect(measure.applyingMeasures.value).toBe(false)
  })

  it('提交期间界面改动不污染已确认的措施快照', async () => {
    const pending = deferred<{ appliedItemCodes: string[] }>()
    mocks.apply.mockReturnValueOnce(pending.promise)
    const measure = useAssessMeasurePrompt({
      editorIdentity: ref({
        patientId: 'P_OLD',
        visitId: 'V_OLD',
        cureNo: 'C_OLD',
        externalParams: { CureNo: 'C_OLD' },
      }),
      activeSheetCode: ref('ASSESS_FORM'),
      formConfig: ref({ code: 'ASSESS_FORM' } as unknown as SheetConfigData),
    })

    measure.openMeasurePromptIfAny(prompt, 'record-1')
    measure.selectedMeasureCodes.value = ['ITEM']
    measure.measureFreqByCode.value = { ITEM: 'q2h' }
    measure.measureGenerateCountByCode.value = { ITEM: 3 }
    const submitting = measure.confirmMeasurePrompt()
    await vi.waitFor(() => expect(mocks.apply).toHaveBeenCalledTimes(1))

    measure.selectedMeasureCodes.value = []
    measure.measureFreqByCode.value = { ITEM: 'ST' }
    measure.measureGenerateCountByCode.value = { ITEM: 0 }
    pending.resolve({ appliedItemCodes: ['ITEM'] })
    await submitting

    expect(mocks.apply).toHaveBeenCalledWith(expect.objectContaining({
      items: [{ itemCode: 'ITEM', freq: 'q2h', generateCount: 3 }],
      sourceRecordId: 'record-1',
    }))
    expect(measure.applyingMeasures.value).toBe(false)
  })

  it('取消二次确认时不提交措施', async () => {
    mocks.warning.mockImplementation((options: { onNegativeClick?: () => void }) => options.onNegativeClick?.())
    const measure = useAssessMeasurePrompt({
      editorIdentity: ref({
        patientId: 'P_OLD',
        visitId: 'V_OLD',
        cureNo: 'C_OLD',
        externalParams: { CureNo: 'C_OLD' },
      }),
      activeSheetCode: ref('ASSESS_FORM'),
      formConfig: ref({ code: 'ASSESS_FORM' } as unknown as SheetConfigData),
    })

    measure.openMeasurePromptIfAny(prompt, 'record-1')
    measure.selectedMeasureCodes.value = ['ITEM']
    await measure.confirmMeasurePrompt()

    expect(mocks.apply).not.toHaveBeenCalled()
    expect(measure.measurePromptVisible.value).toBe(true)
  })

  it('没有编辑器身份快照时不打开措施计划', () => {
    const measure = useAssessMeasurePrompt({
      editorIdentity: ref<SheetEditorIdentity | null>(null),
      activeSheetCode: ref('ASSESS_FORM'),
      formConfig: ref({ code: 'ASSESS_FORM' } as unknown as SheetConfigData),
    })

    measure.openMeasurePromptIfAny(prompt, 'record-1')

    expect(measure.measurePromptVisible.value).toBe(false)
  })
})
