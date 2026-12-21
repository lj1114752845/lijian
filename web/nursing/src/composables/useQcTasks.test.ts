import { beforeEach, describe, expect, it, vi } from 'vitest'
import { watch } from 'vue'
import type { AdverseActionTodo } from '../api/adverseActions'
import type { CheckIssueTodo } from '../api/checkIssues'
import { expandAdversePendingLines } from '../utils/qcAdverseLines'
import { expandCheckPendingLines } from '../utils/qcCheckLines'

const mocks = vi.hoisted(() => ({
  listMyCheckIssues: vi.fn(),
  listMyCheckScores: vi.fn(),
  listMyAdverseActions: vi.fn(),
  completeQcCheckTask: vi.fn(),
  completeQcAdverseTask: vi.fn(),
  session: {
    value: {
      user: {
        permissions: ['clinical:qc-check', 'clinical:qc-adverse'],
        reserved: false,
      },
    },
  },
}))

vi.mock('vue', async (importOriginal) => {
  const actual = await importOriginal<typeof import('vue')>()
  return { ...actual, onMounted: vi.fn(), onUnmounted: vi.fn() }
})

vi.mock('../api/checkIssues', () => ({
  listMyCheckIssues: mocks.listMyCheckIssues,
  listMyCheckScores: mocks.listMyCheckScores,
}))

vi.mock('../api/adverseActions', () => ({
  listMyAdverseActions: mocks.listMyAdverseActions,
}))

vi.mock('../api/realtime', () => ({
  onRealtimeEvent: vi.fn(() => vi.fn()),
}))

vi.mock('./useRealtimeReload', () => ({
  createDebouncedReload: () => ({ schedule: vi.fn(), dispose: vi.fn() }),
}))

vi.mock('./useSession', () => ({
  injectSession: () => ({ session: mocks.session }),
}))

vi.mock('../data/menus', () => ({
  hasPermission: (permissions: string[] | undefined, code: string) =>
    permissions?.includes(code) ?? false,
}))

vi.mock('../utils/qcCheckTask', () => ({
  completeQcCheckTask: mocks.completeQcCheckTask,
}))

vi.mock('../utils/qcAdverseTask', () => ({
  completeQcAdverseTask: mocks.completeQcAdverseTask,
}))

import { useQcTasks } from './useQcTasks'

function issue(partial: Partial<CheckIssueTodo> = {}): CheckIssueTodo {
  return {
    id: 1,
    planId: 1,
    planNo: 'CP1',
    planTitle: '检查计划',
    planStatus: 'IMPROVING',
    planStatusLabel: '整改中',
    recordId: 1,
    description: '整改问题',
    severity: 'MAJOR',
    severityLabel: '严重',
    ownerEmpNo: 'N1',
    ownerName: '护士',
    dueDate: null,
    cureNo: null,
    status: -1,
    statusLabel: '待整改',
    wardCode: 'W1',
    wardName: '一病区',
    doneNote: null,
    ...partial,
  }
}

function adverse(partial: Partial<AdverseActionTodo> = {}): AdverseActionTodo {
  return {
    id: 2,
    eventId: 3,
    eventNo: 'AE1',
    eventTitle: '不良事件',
    eventStatus: 'OPEN',
    eventStatusLabel: '处理中',
    eventType: 'FALL',
    eventTypeLabel: '跌倒',
    content: '整改措施',
    ownerEmpNo: 'N1',
    ownerName: '护士',
    dueDate: null,
    status: -1,
    statusLabel: '待完成',
    wardCode: 'W1',
    deptCode: 'D1',
    patientName: null,
    bedNo: null,
    sortOrder: 1,
    ...partial,
  }
}

beforeEach(() => {
  vi.clearAllMocks()
  mocks.listMyCheckIssues.mockResolvedValue([])
  mocks.listMyCheckScores.mockResolvedValue([])
  mocks.listMyAdverseActions.mockResolvedValue([])
  mocks.completeQcCheckTask.mockResolvedValue(undefined)
  mocks.completeQcAdverseTask.mockResolvedValue(undefined)
})

describe('useQcTasks feedback', () => {
  it('exposes load errors for the view instead of showing a toast', async () => {
    mocks.listMyCheckIssues.mockRejectedValue(new Error('检查加载失败'))
    const tasks = useQcTasks()

    await tasks.load()

    expect(tasks.feedback.value).toEqual({ type: 'error', message: '检查加载失败' })
  })

  it('exposes missing and unfilled evidence prompts', () => {
    const tasks = useQcTasks()
    const confirmLine = expandCheckPendingLines(issue())[0]!

    tasks.viewCheckEvidence(confirmLine)
    expect(tasks.feedback.value).toEqual({ type: 'info', message: '无可查看的证据' })

    const blankEvidenceLine = expandCheckPendingLines(
      issue({
        status: 1,
        evidenceForms: [{ key: 'e1', name: '现场证据', config: '{}', status: 2, data: ' ' }],
      }),
    )[0]!
    tasks.viewCheckEvidence(blankEvidenceLine)
    expect(tasks.feedback.value).toEqual({ type: 'info', message: '该证据尚未填写' })
  })

  it('emits success before refreshing after a check task completes', async () => {
    const tasks = useQcTasks()
    const line = expandCheckPendingLines(issue())[0]!
    const seen: unknown[] = []
    watch(tasks.feedback, (value) => {
      if (value) seen.push(value)
    }, { flush: 'sync' })

    await tasks.runCheck(line)

    expect(mocks.completeQcCheckTask).toHaveBeenCalledOnce()
    expect(seen).toContainEqual({ type: 'success', message: '已完成' })
    expect(tasks.feedback.value).toEqual({ type: 'success', message: '已完成' })
  })

  it('exposes adverse task errors for the view', async () => {
    mocks.completeQcAdverseTask.mockRejectedValue(new Error('措施执行失败'))
    const tasks = useQcTasks()
    const line = expandAdversePendingLines(adverse())[0]!

    await tasks.runAdverse(line)

    expect(tasks.feedback.value).toEqual({ type: 'error', message: '措施执行失败' })
  })
})
