import { describe, expect, it, vi } from 'vitest'

import {
  applyPreviewUnderlinePolicy,
  shouldHideUnderlineInPreview,
} from '../src/ce/previewUnderline'
import type { CeEditorHandle } from '../src/ce/types'

describe('preview underline policy', () => {
  it('defaults to hide when ext missing or empty', () => {
    expect(shouldHideUnderlineInPreview(undefined)).toBe(true)
    expect(shouldHideUnderlineInPreview(null)).toBe(true)
    expect(shouldHideUnderlineInPreview({})).toBe(true)
  })

  it('respects explicit 0/1', () => {
    expect(shouldHideUnderlineInPreview({ HideUnderlineInPreview: 0 })).toBe(false)
    expect(shouldHideUnderlineInPreview({ HideUnderlineInPreview: 1 })).toBe(true)
  })

  it('applies underline:false to each control when hide is on', () => {
    const setControlProperties = vi.fn()
    const editor = {
      getControlList: () => [
        { conceptId: 'a', id: '1', underline: true },
        { conceptId: 'b', id: '2', underline: true },
        { conceptId: 'a', id: '1', underline: true },
      ],
      setControlProperties,
    } as unknown as CeEditorHandle

    applyPreviewUnderlinePolicy(editor, {})
    expect(setControlProperties).toHaveBeenCalledTimes(1)
    const arg = setControlProperties.mock.calls[0][0] as Array<{
      conceptId?: string
      properties: { underline: boolean }
    }>
    expect(arg).toHaveLength(2)
    expect(arg.every((u) => u.properties.underline === false)).toBe(true)

    setControlProperties.mockClear()
    applyPreviewUnderlinePolicy(editor, { HideUnderlineInPreview: 0 })
    expect(setControlProperties).not.toHaveBeenCalled()
  })
})
