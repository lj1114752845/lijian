import { describe, expect, it } from 'vitest'
import {
  CE_BINDABLE_CONTROL_TYPES,
  isCeBindableControlType,
  sanitizeConfigForCe,
} from '../src/ce/sanitizeConfig'
import type { SheetConfigData } from '../src/types/config'

describe('sanitizeConfigForCe', () => {
  it('strips Hide and HideClear without dropping DataSource', () => {
    const input: SheetConfigData = {
      code: 'T',
      name: 't',
      items: [
        {
          code: 'ds',
          caption: 'ds',
          controlType: 'DataSource',
          extProperties: { Hide: 1, HideClear: 1, Required: 1 },
        },
        {
          code: 'name',
          caption: '姓名',
          controlType: 'Text',
          extProperties: { HideClear: 1, ReadOnly: 1 },
        },
      ],
    }
    const out = sanitizeConfigForCe(input)
    expect(out.items[0].controlType).toBe('DataSource')
    expect(out.items[0].extProperties?.Hide).toBeUndefined()
    expect(out.items[0].extProperties?.HideClear).toBeUndefined()
    expect(out.items[0].extProperties?.Required).toBe(1)
    expect(out.items[1].extProperties?.HideClear).toBeUndefined()
    expect(out.items[1].extProperties?.ReadOnly).toBe(1)
    expect(input.items[0].extProperties?.Hide).toBe(1)
  })

  it('clones options so CE edits do not mutate host config', () => {
    const input: SheetConfigData = {
      code: 'T',
      name: 't',
      items: [
        {
          code: 'sel',
          caption: '选',
          controlType: 'Select',
          options: [{ value: 'a', text: 'A' }],
        },
      ],
    }
    const out = sanitizeConfigForCe(input)
    expect(out.items[0].options).not.toBe(input.items[0].options)
    out.items[0].options![0].text = 'B'
    expect(input.items[0].options![0].text).toBe('A')
  })

  it('marks bindable control types for CE', () => {
    expect(isCeBindableControlType('Text')).toBe(true)
    expect(isCeBindableControlType('Date')).toBe(true)
    expect(isCeBindableControlType('DateTime')).toBe(true)
    expect(isCeBindableControlType('Time')).toBe(true)
    expect(isCeBindableControlType('Number')).toBe(true)
    expect(isCeBindableControlType('DataSource')).toBe(false)
    expect(isCeBindableControlType('Hidden')).toBe(false)
    expect(CE_BINDABLE_CONTROL_TYPES).toContain('Select')
    expect(CE_BINDABLE_CONTROL_TYPES).toContain('DateTime')
  })
})
