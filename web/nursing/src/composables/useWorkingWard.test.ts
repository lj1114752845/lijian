import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ref, type Ref } from 'vue'
import type { BedWard } from '../api/bed'
import type { AuthSession } from '../api/types'

const mocks = vi.hoisted(() => ({
  listBedWards: vi.fn(),
  session: null as unknown as Ref<AuthSession | null>,
}))

vi.mock('../api/bed', () => ({
  listBedWards: mocks.listBedWards,
}))

vi.mock('./useSession', () => ({
  injectSession: () => ({ session: mocks.session }),
  useSession: () => ({ session: mocks.session }),
}))

const wards: BedWard[] = [
  { id: 'W1', code: 'NK1W', name: '内科一病区', parentId: 1, parentName: '内科' },
  { id: 'W2', code: 'NK2W', name: '内科二病区', parentId: 1, parentName: '内科' },
]

function session(scopeType: 'DEPT' | 'WARD'): AuthSession {
  const scope =
    scopeType === 'DEPT'
      ? { id: 1, code: 'D1', name: '内科', type: 'DEPT', parentId: null }
      : { id: 9, code: 'NK1W', name: '内科一病区', type: 'WARD', parentId: 1 }
  return {
    accessToken: '',
    refreshToken: '',
    tokenType: 'Bearer',
    expiresIn: 0,
    user: {
      id: 1,
      empNo: 'N1',
      name: '护士',
      reserved: false,
      roles: [],
      permissions: [],
      dataScope: {} as AuthSession['user']['dataScope'],
      defaultDeptId: scope.id,
      defaultDeptName: scope.name,
      scopes: [scope],
    },
  }
}

async function createWorkingWard(scopeType: 'DEPT' | 'WARD' = 'DEPT') {
  vi.resetModules()
  mocks.session = ref<AuthSession | null>(session(scopeType))
  const wardModule = await import('./useWorkingWard')
  const httpModule = await import('../api/http')
  return { ...wardModule, ApiError: httpModule.ApiError }
}

beforeEach(() => {
  vi.clearAllMocks()
})

describe('useWorkingWard feedback', () => {
  it('loads the module ward without requiring a message provider', async () => {
    mocks.listBedWards.mockResolvedValue(wards)
    const { useWorkingWard } = await createWorkingWard()
    const state = useWorkingWard()

    await state.loadWards()

    expect(state.wardCode.value).toBe('NK1W')
    expect(state.availableWards.value).toHaveLength(2)
    expect(state.feedback.value).toBeNull()
  })

  it('exposes API load errors for the view', async () => {
    const { useWorkingWard, ApiError } = await createWorkingWard()
    mocks.listBedWards.mockRejectedValue(new ApiError(500, '病区加载异常', 500))
    const state = useWorkingWard()

    await state.loadWards()

    expect(state.wards.value).toEqual([])
    expect(state.feedback.value).toEqual({ type: 'error', message: '病区加载异常' })
  })

  it('uses the existing fallback text for non-API load errors', async () => {
    const { useWorkingWard } = await createWorkingWard()
    mocks.listBedWards.mockRejectedValue(new Error('offline'))
    const state = useWorkingWard()

    await state.loadWards()

    expect(state.feedback.value).toEqual({ type: 'error', message: '加载病区失败' })
  })

  it('exposes an out-of-scope ward warning without changing the selection', async () => {
    const { useWorkingWard } = await createWorkingWard()
    mocks.listBedWards.mockResolvedValue(wards)
    const state = useWorkingWard()
    await state.loadWards()

    state.setWardByCode('OTHER')

    expect(state.wardCode.value).toBe('NK1W')
    expect(state.feedback.value).toEqual({ type: 'warning', message: '病区不在当前科室范围内' })
  })

  it('exposes the locked-ward prompt when the top scope is a ward', async () => {
    const { useWorkingWard } = await createWorkingWard('WARD')
    const state = useWorkingWard()

    state.setWardByCode('NK2W')

    expect(state.feedback.value).toEqual({
      type: 'info',
      message: '顶栏已固定到病区，模块不可另选',
    })
  })
})
