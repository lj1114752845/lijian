import { describe, expect, it } from 'vitest'

import {
  applyComboboxPick,
  buildInsertPayloadForItem,
  isComboboxControlType,
  readComboboxPickMode,
  sheetControlToCeType,
  isChoiceControlType,
  isCeBindableControlType,
} from '../src'

describe('Combobox helpers', () => {
  it('isComboboxControlType', () => {
    expect(isComboboxControlType('Combobox')).toBe(true)
    expect(isComboboxControlType('Select')).toBe(false)
  })

  it('maps to CE text and is bindable but not choice', () => {
    expect(isCeBindableControlType('Combobox')).toBe(true)
    expect(sheetControlToCeType('Combobox')).toBe('text')
    expect(isChoiceControlType('Combobox')).toBe(false)
  })

  it('readComboboxPickMode defaults to replace', () => {
    expect(readComboboxPickMode(null)).toBe('replace')
    expect(readComboboxPickMode({})).toBe('replace')
    expect(readComboboxPickMode({ ComboboxPickMode: 'replace' })).toBe('replace')
    expect(readComboboxPickMode({ ComboboxPickMode: 'append' })).toBe('append')
  })

  it('applyComboboxPick replace', () => {
    expect(applyComboboxPick('旧内容', '青霉素', 'replace')).toBe('青霉素')
    expect(applyComboboxPick(null, '青霉素', 'replace')).toBe('青霉素')
  })

  it('applyComboboxPick append', () => {
    expect(applyComboboxPick(null, '青霉素', 'append')).toBe('青霉素')
    expect(applyComboboxPick('', '青霉素', 'append')).toBe('青霉素')
    expect(applyComboboxPick('头孢', '青霉素', 'append')).toBe('头孢，青霉素')
    expect(applyComboboxPick('头孢，青霉素', '青霉素', 'append')).toBe('头孢，青霉素')
  })

  it('CE insert payload is text without valueSets', () => {
    const p = buildInsertPayloadForItem({
      code: 'allergy',
      caption: '过敏史',
      controlType: 'Combobox',
      options: [
        { value: 'p', text: '青霉素' },
        { value: 'c', text: '头孢' },
      ],
    })
    expect(p).toMatchObject({ type: 'text', conceptId: 'allergy' })
    expect(p?.valueSets == null || p?.valueSets?.length === 0).toBe(true)
  })
})
