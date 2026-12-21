import { describe, expect, it } from 'vitest'
import { SheetItem } from '../src/entities/meta/SheetItem'
import { validateItem } from '../src/engine/validate'
import {
  isCompleteNumberValue,
  isPartialNumberInput,
  sanitizeNumberInputForCe,
} from '../src/utils/numberInput'

describe('Number input', () => {
  it('allows partial typing', () => {
    expect(isPartialNumberInput('')).toBe(true)
    expect(isPartialNumberInput('-')).toBe(true)
    expect(isPartialNumberInput('36.')).toBe(true)
    expect(isPartialNumberInput('abc')).toBe(false)
  })

  it('accepts finite numbers as complete values', () => {
    expect(isCompleteNumberValue('36.8')).toBe(true)
    expect(isCompleteNumberValue('20')).toBe(true)
    expect(isCompleteNumberValue('abc')).toBe(false)
    expect(isCompleteNumberValue('.')).toBe(false)
  })

  it('sanitizeNumberInputForCe strips illegal suffix for CE text controls', () => {
    expect(sanitizeNumberInputForCe('36.8')).toBe(null)
    expect(sanitizeNumberInputForCe('36.')).toBe(null)
    expect(sanitizeNumberInputForCe('-')).toBe(null)
    expect(sanitizeNumberInputForCe('12a')).toBe('12')
    expect(sanitizeNumberInputForCe('量')).toBe('')
    expect(sanitizeNumberInputForCe('12中文')).toBe('12')
    expect(sanitizeNumberInputForCe('abc')).toBe('')
  })

  it('validateItem rejects non-numeric Number fields', () => {
    const item = new SheetItem({ code: 'RESP', caption: '呼吸', controlType: 'Number' })
    item.data.value = '快'
    expect(validateItem(item)).toContain('呼吸须为数字')
    item.data.value = '20'
    expect(validateItem(item)).toEqual([])
  })
})

