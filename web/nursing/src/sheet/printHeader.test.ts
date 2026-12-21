import { describe, expect, it } from 'vitest'
import { resolvePrintDocument } from './printHeader'

/**
 * 页眉已改为「每个版式自带」（ceDocument.header），
 * 此处只剩占位符展开，不再有拼装/去重标题。
 */
describe('resolvePrintDocument', () => {
  const params = {
    SheetName: '压疮评估',
    PatientName: '李四',
    Gender: '女',
    BedNo: '3',
  }

  it('fills header and main zones', () => {
    const out = resolvePrintDocument(
      {
        header: [{ value: '{{SheetName}}' }],
        main: [{ value: '姓名：{{PatientName}}　床号：{{BedNo}}' }],
      },
      params,
    ) as { header: Array<{ value: string }>; main: Array<{ value: string }> }
    expect(out.header[0].value).toBe('压疮评估')
    expect(out.main[0].value).toBe('姓名：李四　床号：3')
  })

  it('keeps unknown placeholders untouched', () => {
    const out = resolvePrintDocument({ main: [{ value: '{{Nope}}' }] }, params) as {
      main: Array<{ value: string }>
    }
    expect(out.main[0].value).toBe('{{Nope}}')
  })

  it('does not strip the leading sheet title in body', () => {
    const out = resolvePrintDocument(
      {
        main: [
          { value: '压疮评估', size: 18, bold: true, rowFlex: 'center' },
          { value: '\n' },
          { value: '【评估】' },
        ],
      },
      params,
    ) as { main: Array<{ value: string }> }
    expect(out.main.map((x) => x.value)).toEqual(['压疮评估', '\n', '【评估】'])
  })

  it('does not mutate the source document', () => {
    const doc = { main: [{ value: '{{PatientName}}' }] }
    resolvePrintDocument(doc, params)
    expect(doc.main[0].value).toBe('{{PatientName}}')
  })

  it('falls back to empty main for null document', () => {
    expect(resolvePrintDocument(null, params)).toEqual({ main: [] })
  })

  it('fills header nested table cells', () => {
    const out = resolvePrintDocument(
      {
        header: [
          { type: 'table', trList: [{ tdList: [{ value: '{{PatientName}}' }, { value: '{{Gender}}' }] }] },
        ],
        main: [],
      },
      params,
    ) as { header: Array<{ trList: Array<{ tdList: Array<{ value: string }> }> }> }
    expect(out.header[0].trList[0].tdList.map((c) => c.value)).toEqual(['李四', '女'])
  })
})
