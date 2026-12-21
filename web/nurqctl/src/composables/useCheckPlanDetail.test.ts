import { beforeEach, describe, expect, it, vi } from 'vitest'
import { useCheckPlanDetail } from './useCheckPlanDetail'
import { listCheckAssigneeRoles, listUserLookups } from '../api/lookup'
import type { QcCheckIssue, QcCheckPlan, QcCheckScore } from '../api/check'

const mocks = vi.hoisted(() => ({
  message: { success: vi.fn(), error: vi.fn(), warning: vi.fn() },
  dialog: { warning: vi.fn() },
  getCheckPlan: vi.fn(),
  createCheckIssue: vi.fn(),
  deleteCheckIssue: vi.fn(),
}))

// onMounted 立即执行，使 composable 可在组件外调用并触发首次 load
vi.mock('vue', async (importOriginal) => {
  const vue = await importOriginal<typeof import('vue')>()
  return { ...vue, onMounted: (cb: () => unknown) => cb() }
})
vi.mock('vue-router', () => ({
  useRoute: () => ({ params: { id: '1' } }),
  useRouter: () => ({ push: vi.fn() }),
}))
vi.mock('naive-ui', () => ({
  useMessage: () => mocks.message,
  useDialog: () => mocks.dialog,
  NInput: {},
}))
vi.mock('../api/http', () => ({
  ApiError: class ApiError extends Error {},
}))
vi.mock('../api/lookup', () => ({
  listCheckAssigneeRoles: vi.fn(),
  listUserLookups: vi.fn(),
}))
vi.mock('../api/check', () => ({
  getCheckPlan: mocks.getCheckPlan,
  createCheckIssue: mocks.createCheckIssue,
  deleteCheckIssue: mocks.deleteCheckIssue,
  assignCheckIssue: vi.fn(),
  cancelCheckPlan: vi.fn(),
  closeCheckPlan: vi.fn(),
  saveCheckRecord: vi.fn(),
  startCheckPlan: vi.fn(),
  submitCheckRecord: vi.fn(),
  saveCheckScoreEvidence: vi.fn(),
  followupCheckIssue: vi.fn(),
  ISSUE_FOLLOWUP_OPTIONS: [
    { label: '有效', value: 'EFFECTIVE', type: 'success' },
    { label: '无效', value: 'INEFFECTIVE', type: 'error' },
  ],
}))
vi.mock('./useQcRealtimeBridge', () => ({
  useQcRealtimeReload: vi.fn(),
}))

function scoreRow(itemId: number, maxScore: number, result: string | null): QcCheckScore {
  return {
    id: itemId,
    recordId: 9,
    itemId,
    itemContent: `条目${itemId}`,
    itemRole: 'WARD',
    itemRoleLabel: '',
    maxScore,
    required: false,
    sortOrder: itemId,
    result,
    resultLabel: null,
    score: 0,
    remark: null,
    evidenceForms: [],
  }
}

function serverIssue(id: number, description: string): QcCheckIssue {
  return {
    id,
    recordId: 9,
    itemId: 1,
    itemContent: '条目1',
    description,
    severity: 'MINOR',
    severityLabel: '轻微',
    ownerEmpNo: 'E01',
    status: -1,
  }
}

function makePlan(status: string, recordStatus: string): QcCheckPlan {
  return {
    id: 1,
    planNo: 'P1',
    batchNo: null,
    checklistId: 1,
    checklistCode: null,
    checklistName: null,
    title: '测试计划',
    wardCode: 'W1',
    deptCode: 'D1',
    plannedDate: '2026-11-24',
    assigneeEmpNo: 'E01',
    assigneeName: '张三',
    status,
    statusLabel: '',
    remark: null,
    createTime: null,
    updateTime: null,
    record: {
      id: 9,
      planId: 1,
      checklistId: 1,
      status: recordStatus,
      statusLabel: '',
      scoreGot: 0,
      scoreMax: 0,
      passRate: null,
      summary: null,
      checkerEmpNo: null,
      checkerName: null,
      checkedAt: null,
      scores: [scoreRow(1, 10, 'PASS')],
      issues: [],
    },
  }
}

const flush = () => new Promise<void>((resolve) => setTimeout(resolve, 0))

async function setup(plan: QcCheckPlan) {
  mocks.getCheckPlan.mockResolvedValue(plan)
  const detail = useCheckPlanDetail()
  await flush()
  expect(detail.uiNotice.notice.value).toBeNull()
  return detail
}

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(listCheckAssigneeRoles).mockResolvedValue([])
  vi.mocked(listUserLookups).mockResolvedValue([])
})

describe('H13c 保存/删除单条问题后保留其余新建草稿', () => {
  it('persistNewIssue 保存一条后：该条被服务端行替换且不重复，其余新建草稿仍在', async () => {
    const plan = makePlan('IMPROVING', 'SUBMITTED')
    const detail = await setup(plan)
    detail.addIssue()
    detail.addIssue()
    const [a, b] = detail.issues.value
    a.itemId = 1
    a.description = '问题A'
    b.itemId = 1
    b.description = '问题B草稿'
    mocks.createCheckIssue.mockImplementation(async (_planId: number, body: { description: string }) => {
      plan.record!.issues.push(serverIssue(101, body.description))
    })

    await detail.persistNewIssue(a)

    expect(mocks.createCheckIssue).toHaveBeenCalledTimes(1)
    expect(detail.issues.value).toHaveLength(2)
    // 已保存那条：由服务端行替换，仅一行
    const saved = detail.issues.value.filter((i) => i.description === '问题A')
    expect(saved).toHaveLength(1)
    expect(saved[0].id).toBe(101)
    // 其余未落库新建草稿保留
    const drafts = detail.issues.value.filter((i) => i.id == null)
    expect(drafts).toHaveLength(1)
    expect(drafts[0].description).toBe('问题B草稿')
  })

  it('removeIssue 删除已落库问题后：其余新建草稿仍在', async () => {
    const plan = makePlan('IMPROVING', 'SUBMITTED')
    plan.record!.issues.push(serverIssue(101, '已落库问题'))
    const detail = await setup(plan)
    detail.addIssue()
    detail.addIssue()
    detail.issues.value[1].description = '草稿B'
    detail.issues.value[2].description = '草稿C'
    mocks.deleteCheckIssue.mockImplementation(async () => {
      plan.record!.issues = []
    })

    detail.removeIssue(0)
    // 复用既有确认弹窗：确认后执行删除
    expect(mocks.dialog.warning).toHaveBeenCalledTimes(1)
    await mocks.dialog.warning.mock.calls[0][0].onPositiveClick()

    expect(mocks.deleteCheckIssue).toHaveBeenCalledWith(1, 101)
    expect(detail.issues.value).toHaveLength(2)
    expect(detail.issues.value.every((i) => i.id == null)).toBe(true)
    expect(detail.issues.value.map((i) => i.description)).toEqual(['草稿B', '草稿C'])
  })
})

describe('H14 liveScore 分母与后端 computeTotals 口径一致', () => {
  it('NA 与未评不计入分母：只对 PASS/FAIL 累加满分', async () => {
    const plan = makePlan('IN_PROGRESS', 'DRAFT')
    plan.record!.scores = [
      scoreRow(1, 10, 'PASS'),
      scoreRow(2, 10, 'FAIL'),
      scoreRow(3, 10, 'NA'),
      scoreRow(4, 10, null),
    ]
    const detail = await setup(plan)

    // 后端 QcCheckRecordService.computeTotals：NA/未评 continue，分母=10+10
    expect(detail.liveScore.value).toEqual({ got: 10, max: 20, passRate: 50 })
  })

  it('全部 NA/未评时分母为 0、合格率为 null', async () => {
    const plan = makePlan('IN_PROGRESS', 'DRAFT')
    plan.record!.scores = [scoreRow(1, 10, 'NA'), scoreRow(2, 10, null)]
    const detail = await setup(plan)

    expect(detail.liveScore.value).toEqual({ got: 0, max: 0, passRate: null })
  })
})