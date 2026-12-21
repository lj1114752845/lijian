import { describe, expect, it } from 'vitest'
import {
  CE_READONLY_HIGHLIGHT,
  ceFormControlOption,
  ceFormModeRule,
  withCeDesignerEditableTables,
  withCeFormLockedTables,
} from '../src/ce/formDocument'

describe('withCeFormLockedTables', () => {
  it('sets tableToolDisabled, td.deletable=false, control.deletable=false', () => {
    const doc = {
      main: [
        {
          type: 'table',
          trList: [
            {
              tdList: [
                {
                  value: [
                    {
                      type: 'control',
                      value: 'x',
                      control: { type: 'text', conceptId: 'a' },
                    },
                  ],
                },
              ],
            },
          ],
        },
        {
          type: 'control',
          value: '',
          control: { type: 'text', conceptId: 'b' },
        },
      ],
    }
    const out = withCeFormLockedTables(doc) as {
      main: Array<{
        tableToolDisabled?: boolean
        control?: { deletable?: boolean }
        trList?: Array<{
          tdList: Array<{
            deletable?: boolean
            value: Array<{ control?: { deletable?: boolean } }>
          }>
        }>
      }>
    }
    expect(out.main[0].tableToolDisabled).toBe(true)
    expect(out.main[0].trList![0].tdList[0].deletable).toBe(false)
    expect(out.main[0].trList![0].tdList[0].value[0].control?.deletable).toBe(false)
    expect(out.main[1].control?.deletable).toBe(false)
    // 不改原文档
    expect((doc.main[0] as { tableToolDisabled?: boolean }).tableToolDisabled).toBeUndefined()
  })
})

describe('ceFormModeRule', () => {
  it('forces form.controlDeletableDisabled', () => {
    expect(ceFormModeRule({ form: { imagePreviewerDisabled: true } })).toEqual({
      form: { imagePreviewerDisabled: true, controlDeletableDisabled: true },
    })
  })
})

describe('withCeDesignerEditableTables', () => {
  it('clears tableToolDisabled for design resize', () => {
    const doc = {
      main: [
        {
          type: 'table',
          tableToolDisabled: true,
          colgroup: [{ width: 100 }],
          trList: [{ tdList: [{ value: [{ value: 'a' }] }] }],
        },
      ],
    }
    const out = withCeDesignerEditableTables(doc) as {
      main: Array<{ tableToolDisabled?: boolean }>
    }
    expect(out.main[0].tableToolDisabled).toBeUndefined()
    expect((doc.main[0] as { tableToolDisabled?: boolean }).tableToolDisabled).toBe(true)
  })
})

describe('ceFormControlOption', () => {
  it('sets disabledBackgroundColor and invisible brackets', () => {
    expect(ceFormControlOption({ foo: 1 })).toMatchObject({
      foo: 1,
      disabledBackgroundColor: CE_READONLY_HIGHLIGHT,
      bracketColor: '#d03050',
      prefix: '\u2060',
      postfix: '\u2060',
    })
  })
})
