import { describe, expect, it } from 'vitest'

import { composeChoice, missingAdditionalOptions } from '../src/choice/selection'
import type { Flag } from '../src/types/config'

const options = [
  { value: '01', text: '头痛', allowAdditional: 0 as Flag },
  { value: '99', text: '其他', allowAdditional: 1 as Flag },
  { value: '98', text: '备注项', allowAdditional: 1 as Flag },
]

describe('composeChoice / additionalText', () => {
  it('单选无备注：value + text 为选项名，additionalText 为空', () => {
    const snap = composeChoice(options, ['01'], null)
    expect(snap).toEqual({ value: '01', text: '头痛', additionalText: null })
  })

  it('单选其他：text 仅为选项名，备注进 additionalText', () => {
    const snap = composeChoice(options, ['99'], '过敏史')
    expect(snap).toEqual({ value: '99', text: '其他', additionalText: '过敏史' })
  })

  it('多选含其他：text 不含备注括号', () => {
    const snap = composeChoice(options, ['01', '99'], '自行描述')
    expect(snap).toEqual({
      value: '01,99',
      text: '头痛，其他',
      additionalText: '自行描述',
    })
  })

  it('选了 allowAdditional 但未填备注：additionalText 为 null', () => {
    const snap = composeChoice(options, ['99'], '  ')
    expect(snap.additionalText).toBeNull()
  })

  it('missingAdditionalOptions：未填备注时返回缺项', () => {
    expect(missingAdditionalOptions(options, '99', null).map((o) => o.value)).toEqual(['99'])
    expect(missingAdditionalOptions(options, '99', '过敏')).toEqual([])
  })
})
