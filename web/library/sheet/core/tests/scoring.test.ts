import { describe, expect, it, vi } from 'vitest'
import { SheetEngine } from '../src/engine/sheetEngine'
import { configHasWeightedScores, itemHasWeightedScores } from '../src/utils/scoring'

describe('configHasWeightedScores', () => {
  it('true when any option has weightedScore', () => {
    expect(
      configHasWeightedScores({
        items: [
          {
            code: 'A',
            caption: 'a',
            controlType: 'Radio',
            options: [
              { value: '0', text: '无', weightedScore: 0 },
              { value: '1', text: '有', weightedScore: 25 },
            ],
          },
        ],
      } as never),
    ).toBe(true)
  })

  it('false when only zero weights (does not look at a stray score prop)', () => {
    const items = [
      {
        code: 'A',
        caption: 'a',
        controlType: 'Text' as const,
        options: [{ value: 'x', text: 'x', weightedScore: 0 }],
      },
    ]
    // 宿主若误读运行时字段，不应据此判定有计分
    ;(items[0] as { score?: number }).score = 99
    expect(configHasWeightedScores({ items })).toBe(false)
  })

  it('itemHasWeightedScores mirrors option weights', () => {
    expect(itemHasWeightedScores({ options: [{ value: '1', text: '有', weightedScore: 15 }] })).toBe(
      true,
    )
    expect(itemHasWeightedScores({ options: [] })).toBe(false)
  })
})

describe('importJSON score notify', () => {
  it('草稿回显总分未变也发 onScoreChange（宿主顶部总分）', async () => {
    const engine = new SheetEngine()
    engine.loadConfig({
      code: 'SCORE_DRAFT',
      name: '计分草稿',
      items: [
        {
          code: 'A',
          caption: 'A',
          controlType: 'Radio',
          sortOrder: 1,
          options: [
            { value: '0', text: '无', weightedScore: 0 },
            { value: '1', text: '有', weightedScore: 25 },
          ],
        },
      ],
    })
    await engine.createData('SCORE_DRAFT', 'P1', null)
    await engine.setFieldValue('A', '1', '有')
    expect(engine.exportJSON().record.score).toBe(25)
    engine.saveDraft()
    const draft = engine.exportJSON()

    const reopen = new SheetEngine()
    const onScore = vi.fn()
    reopen.subscribe({ onScoreChange: onScore })
    reopen.loadConfig(engine.getSheet()!.toJSON())
    await reopen.importJSON(draft)
    expect(reopen.exportJSON().record.score).toBe(25)
    expect(onScore).toHaveBeenCalled()
    expect(onScore.mock.calls.at(-1)?.[0]).toBe(25)
  })
})
