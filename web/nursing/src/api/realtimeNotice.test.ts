import { describe, expect, it } from 'vitest'
import { realtimeNoticeForMe, type RealtimeEvent } from './realtime'

const notice = (over: Partial<RealtimeEvent>): RealtimeEvent => ({
  v: 1,
  type: 'NOTICE_CHANGED',
  ...over,
})

describe('realtimeNoticeForMe', () => {
  it('非 NOTICE_CHANGED 一律 false', () => {
    expect(realtimeNoticeForMe({ v: 1, type: 'TASK_CHANGED' }, 'N1', 'A1')).toBe(false)
  })

  it('未登录（无工号）false', () => {
    expect(realtimeNoticeForMe(notice({ scope: 'ALL' }), '', 'A1')).toBe(false)
  })

  it('ALL 对登录用户恒为 true', () => {
    expect(realtimeNoticeForMe(notice({ scope: 'ALL' }), 'N1', 'A1')).toBe(true)
  })

  it('WARD：病区一致（忽略大小写与空白）为 true', () => {
    expect(realtimeNoticeForMe(notice({ scope: 'WARD', wardCode: 'a1' }), 'N1', ' A1 ')).toBe(true)
  })

  it('WARD：他病区为 false（不串病区提醒）', () => {
    expect(realtimeNoticeForMe(notice({ scope: 'WARD', wardCode: 'B2' }), 'N1', 'A1')).toBe(false)
  })

  it('WARD：事件或本机缺 wardCode 为 false', () => {
    expect(realtimeNoticeForMe(notice({ scope: 'WARD' }), 'N1', 'A1')).toBe(false)
    expect(realtimeNoticeForMe(notice({ scope: 'WARD', wardCode: 'A1' }), 'N1', '')).toBe(false)
  })

  it('LIST：empNos 含本人（忽略大小写）为 true', () => {
    expect(realtimeNoticeForMe(notice({ scope: 'LIST', empNos: ['n1'] }), 'N1', 'A1')).toBe(true)
  })

  it('LIST：empNos 不含本人或为空为 false', () => {
    expect(realtimeNoticeForMe(notice({ scope: 'LIST', empNos: ['N2'] }), 'N1', 'A1')).toBe(false)
    expect(realtimeNoticeForMe(notice({ scope: 'LIST' }), 'N1', 'A1')).toBe(false)
  })
})
