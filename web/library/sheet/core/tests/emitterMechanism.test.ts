import { describe, expect, it } from 'vitest'

import { Emitter } from '../src/events/emitter'

/**
 * 机制台账·事件组。
 * 覆盖：事件分发带参、退订、同函数二次订阅独立退订、listener 异常隔离。
 */

describe('emitter 机制', () => {
  it('onFieldChange 分发带参', () => {
    const em = new Emitter()
    const got: unknown[][] = []
    em.subscribe({ onFieldChange: (...a) => got.push(a) })
    em.emit('onFieldChange', 'A', 'v', 't', null)
    expect(got).toEqual([['A', 'v', 't', null]])
  })

  it('退订后不再接收', () => {
    const em = new Emitter()
    const got: string[] = []
    const un = em.subscribe({ onFieldChange: (c) => got.push(c) })
    em.emit('onFieldChange', 'A', null, null, null)
    un()
    em.emit('onFieldChange', 'B', null, null, null)
    expect(got).toEqual(['A'])
  })

  it('同一函数二次订阅：退订其一不影响另一', () => {
    const em = new Emitter()
    let n = 0
    const fn = () => {
      n++
    }
    const un1 = em.subscribe({ onFieldChange: fn })
    em.subscribe({ onFieldChange: fn })
    un1()
    em.emit('onFieldChange', 'A', null, null, null)
    expect(n).toBe(1)
  })

  it('listener 抛异常不影响其他 listener', () => {
    const em = new Emitter()
    const got: string[] = []
    em.subscribe({
      onFieldChange: () => {
        throw new Error('boom')
      },
    })
    em.subscribe({ onFieldChange: (c) => got.push(c) })
    em.emit('onFieldChange', 'A', null, null, null)
    expect(got).toEqual(['A'])
  })
})
