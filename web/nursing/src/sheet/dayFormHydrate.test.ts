import { describe, expect, it } from 'vitest'
import { shouldRehydrateDayForm } from './dayFormHydrate'

/**
 * 07a-H1：日项目按「日」存储，与时点无关。
 * 仅日期变化才重建 dayForm；同日切换时点/分钟必须保留未保存草稿。
 */
describe('shouldRehydrateDayForm（07a-H1 日项目草稿保留）', () => {
  it('首次加载（无已 hydrate 日期）应重建', () => {
    expect(shouldRehydrateDayForm(null, '2026-11-14')).toBe(true)
  })

  it('日期变化应重建', () => {
    expect(shouldRehydrateDayForm('2026-11-13', '2026-11-14')).toBe(true)
  })

  it('同日切换时点/分钟（日期不变）不应重建，保留草稿', () => {
    expect(shouldRehydrateDayForm('2026-11-14', '2026-11-14')).toBe(false)
  })

  it('日期清空（换病人重置）应重建', () => {
    expect(shouldRehydrateDayForm('2026-11-14', null)).toBe(true)
  })

  it('双方均为 null 不应重复重建', () => {
    expect(shouldRehydrateDayForm(null, null)).toBe(false)
  })
})