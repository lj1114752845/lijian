import { describe, expect, it } from 'vitest'
import { buildDefaultHeader, fillDefaultHeader, hasVisibleHeader } from './defaultHeader'

type El = Record<string, unknown>

const HEADER = buildDefaultHeader()

describe('默认页眉内容（宿主定义）', () => {
  it('标题 + 六个信息槽位，共 19 个元素', () => {
    const text = HEADER.map((el) => String(el.value ?? '')).join('')
    expect(text).toContain('{{SheetName}}')
    for (const key of ['PatientName', 'Gender', 'AgeText', 'WardName', 'BedNo', 'CureNo']) {
      expect(text).toContain(`{{${key}}}`)
    }
    expect(HEADER).toHaveLength(19)
  })

  it('标题居中加粗 18 号', () => {
    expect(HEADER[0]).toMatchObject({ rowFlex: 'center', bold: true, size: 18 })
  })

  it('末尾不留空段落，整块只有一个换行', () => {
    expect(String(HEADER[HEADER.length - 1].value)).toBe('{{CureNo}}')
    expect(HEADER.filter((el) => el.value === '\n')).toHaveLength(1)
  })

  it('不写 extension.printHeader 注入标记', () => {
    expect(HEADER.some((el) => el.extension != null)).toBe(false)
  })

  it('每次调用返回独立副本', () => {
    const a = buildDefaultHeader()
    a.push({ value: 'x' })
    expect(buildDefaultHeader()).toHaveLength(19)
  })
})

describe('hasVisibleHeader', () => {
  it('有文字/结构才算可见页眉', () => {
    expect(hasVisibleHeader({ header: [{ value: '自定义' }] })).toBe(true)
    expect(hasVisibleHeader({ header: [{ type: 'table', trs: [] }] })).toBe(true)
    expect(hasVisibleHeader({ header: [{ value: '\n' }] })).toBe(false)
    expect(hasVisibleHeader({ header: [{ value: '   ' }] })).toBe(false)
    expect(hasVisibleHeader({ header: [] })).toBe(false)
    expect(hasVisibleHeader({ main: [] })).toBe(false)
    expect(hasVisibleHeader(null)).toBe(false)
  })
})

describe('fillDefaultHeader', () => {
  it('写入页眉并保留正文与纸张', () => {
    const doc = { main: [{ value: '正文' }], page: { width: 794, height: 1123 } }
    const out = fillDefaultHeader(doc) as Record<string, unknown>
    expect(out.header).toEqual(HEADER)
    expect(out.main).toEqual([{ value: '正文' }])
    expect(out.page).toEqual({ width: 794, height: 1123 })
  })

  it('覆盖已有页眉', () => {
    const out = fillDefaultHeader({ header: [{ value: '旧页眉' }], main: [] }) as Record<string, unknown>
    expect(out.header).toEqual(HEADER)
  })

  it('不修改入参，且页眉不是共享引用', () => {
    const doc: Record<string, unknown> = { main: [{ value: '正文' }] }
    const snapshot = JSON.stringify(doc)
    const out = fillDefaultHeader(doc) as Record<string, unknown>
    expect(JSON.stringify(doc)).toBe(snapshot)
    expect(out.header).not.toBe(HEADER)
  })

  it('空文档/旧形态数组也能填', () => {
    expect((fillDefaultHeader(null) as { header: El[] }).header).toEqual(HEADER)
    const out = fillDefaultHeader([{ value: '正文' }]) as { header: El[]; main: El[] }
    expect(out.header).toEqual(HEADER)
    expect(out.main).toEqual([{ value: '正文' }])
  })
})
