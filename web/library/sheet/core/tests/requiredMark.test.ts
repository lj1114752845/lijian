import { describe, expect, it } from 'vitest'
import {
  designRequiredPrefix,
  formRequiredPrefix,
  stripDesignRequiredPrefix,
  stripRequiredMark,
  CE_REQUIRED_MARK,
  CE_REQUIRED_BRACKET_COLOR,
} from '../src/ce/requiredMark'

describe('requiredMark', () => {
  it('keeps red bracket color constant', () => {
    expect(CE_REQUIRED_BRACKET_COLOR).toBe('#d03050')
  })

  it('strips preText leading stars', () => {
    expect(stripRequiredMark('*姓名')).toBe('姓名')
    expect(stripRequiredMark('kg')).toBe('kg')
  })

  it('form prefix uses star or invisible bracket', () => {
    expect(formRequiredPrefix(true)).toBe(CE_REQUIRED_MARK)
    expect(formRequiredPrefix(false)).toBe('\u2060')
  })

  it('design prefix uses *{ when required', () => {
    expect(designRequiredPrefix(true)).toBe('*{')
    expect(designRequiredPrefix(false)).toBe('{')
    expect(stripDesignRequiredPrefix('*{')).toBe('{')
    expect(stripDesignRequiredPrefix('{')).toBe('{')
  })
})
