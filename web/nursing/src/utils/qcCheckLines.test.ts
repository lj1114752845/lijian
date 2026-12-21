import { describe, expect, it } from 'vitest'
import type { CheckIssueTodo, CheckItemTodo } from '../api/checkIssues'
import {
  checkIssueReturned,
  checkReturnReason,
  expandCheckItemPendingLines,
  expandCheckPendingLines,
  sortPendingFirst,
} from './qcCheckLines'

function issue(partial: Partial<CheckIssueTodo> & Pick<CheckIssueTodo, 'id'>): CheckIssueTodo {
  return {
    planId: 1,
    planNo: 'CP1',
    planTitle: 't',
    planStatus: 'IMPROVING',
    planStatusLabel: '整改中',
    recordId: 1,
    description: '问题',
    severity: 'MAJOR',
    severityLabel: '严重',
    ownerEmpNo: 'N1',
    ownerName: '张',
    dueDate: null,
    cureNo: null,
    status: -1,
    statusLabel: '待整改',
    wardCode: 'W1',
    wardName: '病区',
    doneNote: null,
    ...partial,
  }
}

function selfItem(partial: Partial<CheckItemTodo> & Pick<CheckItemTodo, 'id'>): CheckItemTodo {
  return {
    planId: 1,
    planNo: 'CP1',
    planTitle: 't',
    planStatus: 'IN_PROGRESS',
    planStatusLabel: '执行中',
    recordId: 1,
    itemId: 1,
    itemContent: '自查',
    status: -1,
    statusLabel: '待交证',
    wardCode: 'W1',
    wardName: '病区',
    ...partial,
  }
}

describe('qcCheckLines', () => {
  it('打回：无效追踪 reopen 后仍识别', () => {
    const todo = issue({
      id: 1,
      followupResult: 'INEFFECTIVE',
      followupNote: '证据不足',
    })
    expect(checkIssueReturned(todo)).toBe(true)
    expect(checkReturnReason(todo)).toBe('证据不足')
  })

  it('已完成与待办问题都保留在列表', () => {
    const open = expandCheckPendingLines(
      issue({
        id: 1,
        status: -1,
        evidenceForms: [{ key: '1', name: '现场', config: '{}', status: 1 }],
      }),
    )
    const done = expandCheckPendingLines(
      issue({
        id: 2,
        status: 1,
        evidenceForms: [{ key: '1', name: '现场', config: '{}', status: 2, done: true, data: '{}' }],
      }),
    )
    expect(open).toHaveLength(1)
    expect(open[0].done).toBe(false)
    expect(done).toHaveLength(1)
    expect(done[0].done).toBe(true)
  })

  it('已交证自查仍保留可见', () => {
    const lines = expandCheckItemPendingLines(
      selfItem({
        id: 9,
        status: 1,
        evidenceForms: [{ key: '1', name: '现场', config: '{}', status: 2, done: true, data: '{}' }],
      }),
    )
    expect(lines).toHaveLength(1)
    expect(lines[0].done).toBe(true)
  })

  it('未完成优先排序', () => {
    const sorted = sortPendingFirst(
      [
        { id: 'done', pending: false },
        { id: 'open', pending: true },
        { id: 'done2', pending: false },
      ],
      (x) => x.pending,
    )
    expect(sorted.map((x) => x.id)).toEqual(['open', 'done', 'done2'])
  })

  it('同态按时间近→远', () => {
    const sorted = sortPendingFirst(
      [
        { id: 'old-open', pending: true, t: 1 },
        { id: 'new-done', pending: false, t: 9 },
        { id: 'new-open', pending: true, t: 8 },
        { id: 'old-done', pending: false, t: 2 },
      ],
      (x) => x.pending,
      (x) => x.t,
    )
    expect(sorted.map((x) => x.id)).toEqual(['new-open', 'old-open', 'new-done', 'old-done'])
  })
})
