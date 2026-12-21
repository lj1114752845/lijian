import { describe, expect, it } from 'vitest'

import {
  DEFAULT_FILE_ACCEPT_SUFFIXES,
  MEDIA_MULTI_SEP,
  fileMatchesSuffixes,
  isMediaValueEmpty,
  parseMediaEntries,
  readFileAcceptSuffixes,
  readMediaMaxCount,
  serializeMediaEntries,
} from '../src/utils/mediaUpload'

describe('mediaUpload', () => {
  it('serializes empty to null', () => {
    expect(serializeMediaEntries([])).toEqual({ value: null, text: null })
    expect(isMediaValueEmpty(null)).toBe(true)
    expect(isMediaValueEmpty('')).toBe(true)
  })

  it('stores url in value and name in text', () => {
    const { value, text } = serializeMediaEntries([
      { url: 'https://a/x.png', name: 'x.png' },
      { url: 'https://b/y.pdf', name: 'y.pdf' },
    ])
    expect(value).toBe(`https://a/x.png${MEDIA_MULTI_SEP}https://b/y.pdf`)
    expect(text).toBe(`x.png${MEDIA_MULTI_SEP}y.pdf`)
    expect(parseMediaEntries(value, text)).toEqual([
      { url: 'https://a/x.png', name: 'x.png' },
      { url: 'https://b/y.pdf', name: 'y.pdf' },
    ])
    expect(isMediaValueEmpty(value)).toBe(false)
  })

  it('defaults file suffixes and Multi max', () => {
    expect(readFileAcceptSuffixes(null)).toEqual([...DEFAULT_FILE_ACCEPT_SUFFIXES])
    expect(readMediaMaxCount({ Multi: 1 })).toBe(9)
    expect(readMediaMaxCount({})).toBe(1)
    expect(readMediaMaxCount({ MaxCount: 3 })).toBe(3)
    expect(fileMatchesSuffixes('a.PDF', ['.pdf'])).toBe(true)
    expect(fileMatchesSuffixes('a.exe', ['.pdf'])).toBe(false)
  })
})
