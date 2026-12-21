import { describe, expect, it } from 'vitest'
import { fillPlaceholders, hasPlaceholders } from '../src/ce/placeholder'
import {
  EMPTY_HEADER_LINE,
  hasHeaderArea,
  setHeaderArea,
} from '../src/ce/headerArea'

describe('fillPlaceholders', () => {
  const params = { PatientName: '张三', BedNo: '03', SheetName: '跌倒评估' }

  it('replaces in header and main', () => {
    const doc = {
      header: [{ value: '{{SheetName}}' }],
      main: [{ value: '姓名：{{PatientName}}　床号：{{BedNo}}' }],
    }
    const out = fillPlaceholders(doc, params) as {
      header: Array<{ value: string }>
      main: Array<{ value: string }>
    }
    expect(out.header[0].value).toBe('跌倒评估')
    expect(out.main[0].value).toBe('姓名：张三　床号：03')
  })

  it('keeps unknown placeholders by default', () => {
    const doc = { main: [{ value: '值：{{Nope}}' }] }
    const out = fillPlaceholders(doc, params) as { main: Array<{ value: string }> }
    expect(out.main[0].value).toBe('值：{{Nope}}')
  })

  it('clears unknown placeholders when keepUnknown=false', () => {
    const doc = { main: [{ value: '值：{{Nope}}' }] }
    const out = fillPlaceholders(doc, params, { keepUnknown: false }) as {
      main: Array<{ value: string }>
    }
    expect(out.main[0].value).toBe('值：')
  })

  it('known key with null value becomes empty', () => {
    const doc = { main: [{ value: '年龄：{{AgeText}}' }] }
    const out = fillPlaceholders(doc, { AgeText: null }) as { main: Array<{ value: string }> }
    expect(out.main[0].value).toBe('年龄：')
  })

  it('replaces inside table cells', () => {
    const doc = {
      header: [
        {
          type: 'table',
          trList: [{ tdList: [{ value: '{{PatientName}}' }, { value: '{{BedNo}}' }] }],
        },
      ],
    }
    const out = fillPlaceholders(doc, params) as {
      header: Array<{ trList: Array<{ tdList: Array<{ value: string }> }> }>
    }
    expect(out.header[0].trList[0].tdList[0].value).toBe('张三')
    expect(out.header[0].trList[0].tdList[1].value).toBe('03')
  })

  it('does not mutate input', () => {
    const doc = { main: [{ value: '{{PatientName}}' }] }
    fillPlaceholders(doc, params)
    expect(doc.main[0].value).toBe('{{PatientName}}')
  })

  it('tolerates whitespace inside braces', () => {
    const doc = { main: [{ value: '{{ PatientName }}' }] }
    const out = fillPlaceholders(doc, params) as { main: Array<{ value: string }> }
    expect(out.main[0].value).toBe('张三')
  })

  it('returns non-object input untouched', () => {
    expect(fillPlaceholders('x', params)).toBe('x')
    expect(fillPlaceholders(null, params)).toBeNull()
  })
})

describe('hasPlaceholders', () => {
  it('detects placeholders in nested zones', () => {
    expect(hasPlaceholders({ header: [{ value: '{{A}}' }], main: [] })).toBe(true)
    expect(hasPlaceholders({ main: [{ value: '普通文字' }] })).toBe(false)
    expect(hasPlaceholders(null)).toBe(false)
  })
})

describe('hasHeaderArea / setHeaderArea', () => {
  it('detects visible header content', () => {
    expect(hasHeaderArea({ header: [{ value: '标题' }], main: [] })).toBe(true)
    expect(hasHeaderArea({ header: [{ value: '  ' }], main: [] })).toBe(false)
    expect(hasHeaderArea({ main: [] })).toBe(false)
  })

  it('sets and clears header', () => {
    const withHeader = setHeaderArea({ main: [] }, [{ value: 'H' }]) as {
      header: Array<{ value: string }>
    }
    expect(withHeader.header[0].value).toBe('H')
    const cleared = setHeaderArea(withHeader, null) as { header?: unknown }
    expect(cleared.header).toBeUndefined()
  })

  it('EMPTY_HEADER_LINE 只占高度、不算可见页眉（保存时会被丢弃）', () => {
    const doc = setHeaderArea({ main: [] }, [{ ...EMPTY_HEADER_LINE }]) as {
      header?: unknown[]
    }
    expect(doc.header).toHaveLength(1)
    expect(hasHeaderArea(doc)).toBe(false)
  })
})
