import { describe, expect, it } from 'vitest'

import { SheetItem } from '../src/entities/meta/SheetItem'
import { validateItem } from '../src/engine/validate'
import type { SheetItemData } from '../src/types/config'

/**
 * validate 机制系统测试（机制台账·校验组）。
 * 直接驱动真实 validateItem，覆盖：不可见不校验 / 必填 / 数字完整性 /
 * CustomRegex / 补充说明 / 媒体判空 / TableSheet 至少一行。正+负+边界。
 */

function item(p: Partial<SheetItemData> & { code: string }): SheetItem {
  const it1 = new SheetItem({
    caption: p.code,
    controlType: 'Text',
    sortOrder: 1,
    ...p,
  } as SheetItemData)
  // 真实流程 loadConfig 后会 resetRuntime 从 ext 初始化 ui 标志，夹具须等价
  it1.resetRuntime()
  return it1
}

describe('校验机制：可见性与必填', () => {
  it('不可见字段不校验（即使必填且为空）', () => {
    const it1 = item({ code: 'H', extProperties: { Required: 1, Hide: 1 } })
    expect(validateItem(it1)).toEqual([])
  })

  it('必填且为空 → 必填错误', () => {
    const it1 = item({ code: 'R', extProperties: { Required: 1 } })
    expect(validateItem(it1)).toEqual(['请填写R'])
  })

  it('必填已填 → 无错误', () => {
    const it1 = item({ code: 'R', extProperties: { Required: 1 } })
    it1.data.value = 'x'
    expect(validateItem(it1)).toEqual([])
  })

  it('非必填且为空 → 无错误', () => {
    const it1 = item({ code: 'O' })
    expect(validateItem(it1)).toEqual([])
  })
})

describe('校验机制：数字完整性', () => {
  const num = (v: string | null) => {
    const it1 = item({ code: 'N', controlType: 'Number' })
    it1.data.value = v
    return validateItem(it1)
  }

  it('完整数字（整数/小数/负数/前导点）通过', () => {
    expect(num('36.5')).toEqual([])
    expect(num('72')).toEqual([])
    expect(num('-3')).toEqual([])
    expect(num('.5')).toEqual([])
  })

  it('半截输入（- / . / -.）判为不完整', () => {
    expect(num('-')).toEqual(['N须为数字'])
    expect(num('.')).toEqual(['N须为数字'])
    expect(num('-.')).toEqual(['N须为数字'])
  })

  it('非数字文本判为不完整', () => {
    expect(num('abc')).toEqual(['N须为数字'])
    expect(num('12a')).toEqual(['N须为数字'])
  })

  it('空数字不报数字错误（交由必填判定）', () => {
    expect(num(null)).toEqual([])
    expect(num('')).toEqual([])
  })
})

describe('校验机制：CustomRegex', () => {
  it('值不匹配 → 默认格式错误', () => {
    const it1 = item({ code: 'C', extProperties: { CustomRegex: '^[0-9]+$' } })
    it1.data.value = 'abc'
    expect(validateItem(it1)).toEqual(['格式不正确'])
  })

  it('值不匹配 → 自定义错误文案', () => {
    const it1 = item({
      code: 'C',
      extProperties: { CustomRegex: '^[0-9]+$', CustomRegexMessage: '须为纯数字' },
    })
    it1.data.value = 'abc'
    expect(validateItem(it1)).toEqual(['须为纯数字'])
  })

  it('值匹配 → 无错误', () => {
    const it1 = item({ code: 'C', extProperties: { CustomRegex: '^[0-9]+$' } })
    it1.data.value = '123'
    expect(validateItem(it1)).toEqual([])
  })

  it('非法正则 → 配置无效错误（不抛异常）', () => {
    const it1 = item({ code: 'C', extProperties: { CustomRegex: '[' } })
    it1.data.value = 'x'
    expect(validateItem(it1)).toEqual(['校验规则配置无效'])
  })
})

describe('校验机制：选项补充说明', () => {
  const withOpt = (additional: string | null) => {
    const it1 = item({
      code: 'S',
      controlType: 'Select',
      options: [{ value: 'O', text: '其他', allowAdditional: 1 }],
    })
    it1.options = it1.getStaticOptions()
    it1.data.value = 'O'
    it1.data.additionalText = additional
    return validateItem(it1)
  }

  it('选中需补充选项且未填补充 → 错误', () => {
    expect(withOpt(null)).toEqual(['请填写「其他」的补充说明'])
  })

  it('选中需补充选项且已填补充 → 无错误', () => {
    expect(withOpt('手输说明')).toEqual([])
  })
})

describe('校验机制：媒体判空', () => {
  it('Image 必填且空 → 请上传', () => {
    const it1 = item({ code: 'I', controlType: 'Image', extProperties: { Required: 1 } })
    expect(validateItem(it1)).toEqual(['请上传I'])
  })

  it('Image 必填有 url → 无错误', () => {
    const it1 = item({ code: 'I', controlType: 'Image', extProperties: { Required: 1 } })
    it1.data.value = 'http://x/a.png'
    expect(validateItem(it1)).toEqual([])
  })
})

describe('校验机制：TableSheet 至少一行', () => {
  it('必填且空 → 请添加', () => {
    const it1 = item({ code: 'T', controlType: 'TableSheet', extProperties: { Required: 1 } })
    expect(validateItem(it1)).toEqual(['请添加T'])
  })

  it('必填且有行 → 无错误', () => {
    const it1 = item({ code: 'T', controlType: 'TableSheet', extProperties: { Required: 1 } })
    it1.data.value = 'row1'
    expect(validateItem(it1)).toEqual([])
  })
})
