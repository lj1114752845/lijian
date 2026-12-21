import { describe, expect, it } from 'vitest'
import {
  canCompleteNurseTask,
  isNurseTaskDoneLate,
  isNurseTaskOverdue,
  matchNurseTaskStatusFilter,
  nurseTaskChip,
  nurseTaskStatusLabel,
  NURSE_TASK_STATUS,
} from './nurseTaskStatus'

const PAST = new Date(Date.now() - 3600_000).toISOString()
const FUTURE = new Date(Date.now() + 3600_000).toISOString()

describe('逾期与超时完成靠时间字段推导', () => {
  it('待办且已过截止时间才算逾期', () => {
    expect(isNurseTaskOverdue({ status: NURSE_TASK_STATUS.PENDING, dueTime: PAST })).toBe(true)
    expect(isNurseTaskOverdue({ status: NURSE_TASK_STATUS.PENDING, dueTime: FUTURE })).toBe(false)
    expect(isNurseTaskOverdue({ status: NURSE_TASK_STATUS.PENDING, dueTime: null })).toBe(false)
    // 已完成即使过期也不是「逾期」，而是「超时完成」
    expect(isNurseTaskOverdue({ status: NURSE_TASK_STATUS.DONE, dueTime: PAST })).toBe(false)
  })

  it('完成时间晚于截止时间才算超时完成', () => {
    expect(
      isNurseTaskDoneLate({
        status: NURSE_TASK_STATUS.DONE,
        dueTime: PAST,
        completeTime: new Date().toISOString(),
      }),
    ).toBe(true)
    expect(
      isNurseTaskDoneLate({
        status: NURSE_TASK_STATUS.DONE,
        dueTime: FUTURE,
        completeTime: new Date().toISOString(),
      }),
    ).toBe(false)
    expect(isNurseTaskDoneLate({ status: NURSE_TASK_STATUS.DONE, dueTime: PAST })).toBe(false)
  })
})

describe('nurseTaskChip', () => {
  it('待办页只标异常情形，不每行都挂「待办」', () => {
    expect(nurseTaskChip({ status: NURSE_TASK_STATUS.PENDING, dueTime: FUTURE })).toBeNull()
    expect(nurseTaskChip({ status: NURSE_TASK_STATUS.PENDING, dueTime: PAST })).toEqual({
      text: '已超时',
      tone: 'warn',
    })
    expect(nurseTaskChip({ status: NURSE_TASK_STATUS.SKIPPED })).toEqual({
      text: '未执行',
      tone: 'skip',
    })
    expect(nurseTaskChip({ status: NURSE_TASK_STATUS.NOT_REQUIRED })).toEqual({
      text: '无需执行',
      tone: 'skip',
    })
    expect(nurseTaskChip({ status: NURSE_TASK_STATUS.DONE_CANCELLED })).toEqual({
      text: '已执行作废',
      tone: 'cancelled',
    })
  })

  it('全部页补出常规状态', () => {
    expect(nurseTaskChip({ status: NURSE_TASK_STATUS.PENDING, dueTime: FUTURE }, true)).toEqual({
      text: '待办',
      tone: 'pending',
    })
    expect(nurseTaskChip({ status: NURSE_TASK_STATUS.DONE, dueTime: FUTURE }, true)).toEqual({
      text: '已完成',
      tone: 'done',
    })
    expect(nurseTaskChip({ status: NURSE_TASK_STATUS.CANCELLED }, true)).toEqual({
      text: '已取消',
      tone: 'cancelled',
    })
  })
})

describe('桶与可完成判定', () => {
  it('只有未完成可点完成（逾期也算未完成）', () => {
    expect(canCompleteNurseTask(NURSE_TASK_STATUS.PENDING)).toBe(true)
    expect(canCompleteNurseTask(NURSE_TASK_STATUS.DONE)).toBe(false)
    expect(canCompleteNurseTask(NURSE_TASK_STATUS.SKIPPED)).toBe(false)
    expect(canCompleteNurseTask(NURSE_TASK_STATUS.NOT_REQUIRED)).toBe(false)
    expect(canCompleteNurseTask(null)).toBe(false)
  })

  it('待办桶含未完成与未到点的无需执行，到点后移出，已取消桶含取消/作废/未执行三态', () => {
    const now = Date.parse('2026-11-23T10:00:00+08:00')
    const future = '2026-11-23T11:00:00+08:00'
    const past = '2026-11-23T09:00:00+08:00'
    expect(matchNurseTaskStatusFilter({ status: NURSE_TASK_STATUS.PENDING }, 'pending', now)).toBe(
      true,
    )
    // 5 未执行是终态，不进待办桶，归「已取消/未执行」桶
    expect(matchNurseTaskStatusFilter({ status: NURSE_TASK_STATUS.SKIPPED }, 'pending', now)).toBe(
      false,
    )
    expect(
      matchNurseTaskStatusFilter({ status: NURSE_TASK_STATUS.SKIPPED }, 'cancelled', now),
    ).toBe(true)
    expect(
      matchNurseTaskStatusFilter(
        { status: NURSE_TASK_STATUS.NOT_REQUIRED, planTime: future },
        'pending',
        now,
      ),
    ).toBe(true)
    expect(
      matchNurseTaskStatusFilter(
        { status: NURSE_TASK_STATUS.NOT_REQUIRED, planTime: past },
        'pending',
        now,
      ),
    ).toBe(false)
    expect(
      matchNurseTaskStatusFilter({ status: NURSE_TASK_STATUS.NOT_REQUIRED }, 'pending', now),
    ).toBe(false)
    expect(
      matchNurseTaskStatusFilter(
        { status: NURSE_TASK_STATUS.NOT_REQUIRED, planTime: past },
        'noExec',
        now,
      ),
    ).toBe(true)
    expect(matchNurseTaskStatusFilter({ status: NURSE_TASK_STATUS.DONE }, 'noExec', now)).toBe(
      false,
    )
    expect(matchNurseTaskStatusFilter({ status: NURSE_TASK_STATUS.DONE }, 'pending', now)).toBe(
      false,
    )
    expect(matchNurseTaskStatusFilter({ status: NURSE_TASK_STATUS.DONE }, 'done', now)).toBe(true)
    expect(
      matchNurseTaskStatusFilter({ status: NURSE_TASK_STATUS.CANCELLED }, 'cancelled', now),
    ).toBe(true)
    expect(
      matchNurseTaskStatusFilter({ status: NURSE_TASK_STATUS.DONE_CANCELLED }, 'cancelled', now),
    ).toBe(true)
    expect(
      matchNurseTaskStatusFilter({ status: NURSE_TASK_STATUS.PENDING }, 'cancelled', now),
    ).toBe(false)
    expect(matchNurseTaskStatusFilter({ status: NURSE_TASK_STATUS.NOT_REQUIRED }, 'all', now)).toBe(
      true,
    )
  })

  it('中文名与码表一致', () => {
    expect(nurseTaskStatusLabel(NURSE_TASK_STATUS.PENDING)).toBe('待办')
    expect(nurseTaskStatusLabel(NURSE_TASK_STATUS.DONE)).toBe('已完成')
    expect(nurseTaskStatusLabel(NURSE_TASK_STATUS.CANCELLED)).toBe('已取消')
    expect(nurseTaskStatusLabel(NURSE_TASK_STATUS.DONE_CANCELLED)).toBe('已执行作废')
    expect(nurseTaskStatusLabel(NURSE_TASK_STATUS.SKIPPED)).toBe('未执行')
    expect(nurseTaskStatusLabel(NURSE_TASK_STATUS.NOT_REQUIRED)).toBe('无需执行')
    expect(nurseTaskStatusLabel(null)).toBe('—')
  })
})
