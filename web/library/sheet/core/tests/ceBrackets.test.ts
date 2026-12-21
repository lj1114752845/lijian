import { describe, expect, it } from 'vitest'

import {
  CE_INVISIBLE_BRACKET,
  ceInvisibleBracketControlOption,
  withCeInvisibleBrackets,
} from '../src/ce/brackets'

describe('ce invisible brackets', () => {
  it('sets editor control prefix/postfix to WORD JOINER (not ZWSP)', () => {
    expect(CE_INVISIBLE_BRACKET).toBe('\u2060')
    expect(CE_INVISIBLE_BRACKET).not.toBe('\u200b')
    expect(ceInvisibleBracketControlOption({ borderWidth: 1 })).toEqual({
      borderWidth: 1,
      bracketColor: '#d03050',
      prefix: CE_INVISIBLE_BRACKET,
      postfix: CE_INVISIBLE_BRACKET,
    })
  })

  it('rewrites expanded PREFIX/POSTFIX and mistaken ZWSP', () => {
    const doc = {
      main: [
        {
          type: 'control',
          controlComponent: 'prefix',
          value: '{',
          control: { type: 'text', prefix: '{', postfix: '}' },
        },
        {
          type: 'control',
          controlComponent: 'postfix',
          value: '\u200b',
          control: { type: 'text', prefix: '\u200b', postfix: '\u200b' },
        },
        {
          type: 'control',
          value: '',
          control: { type: 'text', conceptId: 'n', prefix: '', postfix: '' },
        },
      ],
    }
    const out = withCeInvisibleBrackets(doc) as {
      main: Array<Record<string, unknown>>
    }
    expect(out.main[0].value).toBe(CE_INVISIBLE_BRACKET)
    expect((out.main[0].control as Record<string, string>).prefix).toBe(
      CE_INVISIBLE_BRACKET,
    )
    expect(out.main[1].value).toBe(CE_INVISIBLE_BRACKET)
    expect((out.main[2].control as Record<string, string>).postfix).toBe(
      CE_INVISIBLE_BRACKET,
    )
  })
})
