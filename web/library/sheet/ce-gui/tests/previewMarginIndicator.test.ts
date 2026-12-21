import { describe, expect, it } from 'vitest'
import { previewMarginIndicatorColor } from '../src/ce/previewMarginIndicator'

describe('预览/只读/打印隐藏页边距 L 角标（修复：质控预览与归档查看残留角标）', () => {
  it('填写态保留默认角标颜色（不覆盖）', () => {
    expect(previewMarginIndicatorColor(false)).toBeUndefined()
  })

  it('预览态角标透明（隐藏 L 角标）', () => {
    expect(previewMarginIndicatorColor(true)).toBe('transparent')
  })
})