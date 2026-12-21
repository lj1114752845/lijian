import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { CareTplItemRow, CareTplRow } from '../api/careRules'
import { useCareTplManage } from './useCareTplManage'

const mocks = vi.hoisted(() => ({
  listCareTpls: vi.fn(),
  listCareTplItems: vi.fn(),
  listMetadataLookups: vi.fn(),
  messageError: vi.fn(),
  messageSuccess: vi.fn(),
}))

vi.mock('vue', async (importOriginal) => {
  const actual = await importOriginal<typeof import('vue')>()
  return { ...actual, onMounted: vi.fn() }
})

vi.mock('naive-ui', () => ({
  NButton: {},
  NPopconfirm: {},
  NSpace: {},
  NTag: {},
  useMessage: () => ({ error: mocks.messageError, success: mocks.messageSuccess }),
}))

vi.mock('../components/ConfirmDeleteButton.vue', () => ({ default: {} }))
vi.mock('../api/lookup', () => ({ listMetadataLookups: mocks.listMetadataLookups }))
vi.mock('../api/careRules', () => ({
  createCareTpl: vi.fn(),
  createCareTplItem: vi.fn(),
  deleteCareTpl: vi.fn(),
  deleteCareTplItem: vi.fn(),
  listCareTplItems: mocks.listCareTplItems,
  listCareTpls: mocks.listCareTpls,
  updateCareTpl: vi.fn(),
  updateCareTplItem: vi.fn(),
  updateCareTplStatus: vi.fn(),
}))

const tplA: CareTplRow = {
  code: 'TPL_A',
  name: '模板 A',
  wardScope: '*',
  enabled: 1,
  sortNo: 0,
}
const tplB: CareTplRow = { ...tplA, code: 'TPL_B', name: '模板 B' }
const itemA: CareTplItemRow = {
  id: 'ITEM_A',
  tplCode: 'TPL_A',
  itemCode: 'PATROL_A',
  itemName: '措施 A',
  execType: 'patrol',
  autoExec: 0,
  enabled: 1,
  sortNo: 0,
}
const itemB: CareTplItemRow = {
  ...itemA,
  id: 'ITEM_B',
  tplCode: 'TPL_B',
  itemCode: 'PATROL_B',
  itemName: '措施 B',
}

function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (reason: unknown) => void
  const promise = new Promise<T>((res, rej) => {
    resolve = res
    reject = rej
  })
  return { promise, resolve, reject }
}

beforeEach(() => {
  vi.clearAllMocks()
  mocks.listCareTpls.mockResolvedValue([tplA, tplB])
  mocks.listCareTplItems.mockResolvedValue([itemA])
  mocks.listMetadataLookups.mockResolvedValue([])
})

describe('useCareTplManage 加载状态', () => {
  it('模板加载失败展示错误态，重试成功后恢复数据', async () => {
    mocks.listCareTpls
      .mockRejectedValueOnce(new Error('模板服务异常'))
      .mockResolvedValueOnce([tplA])
    const manage = useCareTplManage()

    await manage.loadTpls()
    expect(manage.tplError.value).toBe('模板服务异常')
    expect(manage.rows.value).toEqual([])
    expect(manage.loading.value).toBe(false)

    await manage.loadTpls()
    expect(manage.tplError.value).toBeNull()
    expect(manage.rows.value).toEqual([tplA])
  })

  it('模板迟到成功不得覆盖新列表或清空新选择', async () => {
    const first = deferred<CareTplRow[]>()
    const second = deferred<CareTplRow[]>()
    mocks.listCareTpls
      .mockReturnValueOnce(first.promise)
      .mockReturnValueOnce(second.promise)
    const manage = useCareTplManage()
    manage.itemsContext.code = tplB.code
    manage.itemsContext.name = tplB.name

    const firstLoad = manage.loadTpls()
    const secondLoad = manage.loadTpls()
    second.resolve([tplA, tplB])
    await secondLoad
    first.resolve([tplA])
    await firstLoad

    expect(manage.rows.value).toEqual([tplA, tplB])
    expect(manage.itemsContext.code).toBe(tplB.code)
    expect(manage.itemsContext.name).toBe(tplB.name)
    expect(manage.tplError.value).toBeNull()
    expect(manage.loading.value).toBe(false)
  })

  it('模板旧失败不清空新数据，也不提前复位 loading', async () => {
    const first = deferred<CareTplRow[]>()
    const second = deferred<CareTplRow[]>()
    mocks.listCareTpls
      .mockReturnValueOnce(first.promise)
      .mockReturnValueOnce(second.promise)
    const manage = useCareTplManage()

    const firstLoad = manage.loadTpls()
    const secondLoad = manage.loadTpls()
    first.reject(new Error('旧模板失败'))
    await firstLoad
    expect(manage.tplError.value).toBeNull()
    expect(manage.loading.value).toBe(true)

    second.resolve([tplB])
    await secondLoad
    expect(manage.rows.value).toEqual([tplB])
    expect(manage.tplError.value).toBeNull()
    expect(manage.loading.value).toBe(false)
  })

  it('措施加载失败展示错误态，重试成功后恢复数据', async () => {
    mocks.listCareTplItems
      .mockRejectedValueOnce(new Error('措施服务异常'))
      .mockResolvedValueOnce([itemA])
    const manage = useCareTplManage()
    manage.itemsContext.code = tplA.code

    await manage.loadItems()
    expect(manage.itemError.value).toBe('措施服务异常')
    expect(manage.items.value).toEqual([])
    expect(manage.itemLoading.value).toBe(false)

    await manage.loadItems()
    expect(manage.itemError.value).toBeNull()
    expect(manage.items.value).toEqual([itemA])
  })

  it('迟到成功不得覆盖新模板数据', async () => {
    const first = deferred<CareTplItemRow[]>()
    const second = deferred<CareTplItemRow[]>()
    mocks.listCareTplItems
      .mockReturnValueOnce(first.promise)
      .mockReturnValueOnce(second.promise)
    const manage = useCareTplManage()

    manage.itemsContext.code = tplA.code
    const firstLoad = manage.loadItems()
    manage.itemsContext.code = tplB.code
    const secondLoad = manage.loadItems()

    second.resolve([itemB])
    await secondLoad
    first.resolve([itemA])
    await firstLoad

    expect(mocks.listCareTplItems.mock.calls).toEqual([[tplA.code], [tplB.code]])
    expect(manage.items.value).toEqual([itemB])
    expect(manage.itemError.value).toBeNull()
    expect(manage.itemLoading.value).toBe(false)
  })

  it('旧模板失败不清空新数据，也不提前复位 loading', async () => {
    const first = deferred<CareTplItemRow[]>()
    const second = deferred<CareTplItemRow[]>()
    mocks.listCareTplItems
      .mockReturnValueOnce(first.promise)
      .mockReturnValueOnce(second.promise)
    const manage = useCareTplManage()

    manage.itemsContext.code = tplA.code
    const firstLoad = manage.loadItems()
    manage.itemsContext.code = tplB.code
    const secondLoad = manage.loadItems()

    first.reject(new Error('旧模板失败'))
    await firstLoad
    expect(manage.itemError.value).toBeNull()
    expect(manage.itemLoading.value).toBe(true)

    second.resolve([itemB])
    await secondLoad
    expect(manage.items.value).toEqual([itemB])
    expect(manage.itemError.value).toBeNull()
    expect(manage.itemLoading.value).toBe(false)
  })

  it('同模板重复加载仍按请求序号丢弃旧响应', async () => {
    const first = deferred<CareTplItemRow[]>()
    const second = deferred<CareTplItemRow[]>()
    mocks.listCareTplItems
      .mockReturnValueOnce(first.promise)
      .mockReturnValueOnce(second.promise)
    const manage = useCareTplManage()
    manage.itemsContext.code = tplA.code

    const firstLoad = manage.loadItems()
    const secondLoad = manage.loadItems()
    second.resolve([itemB])
    await secondLoad
    first.reject(new Error('旧请求失败'))
    await firstLoad

    expect(manage.items.value).toEqual([itemB])
    expect(manage.itemError.value).toBeNull()
    expect(manage.itemLoading.value).toBe(false)
  })
})
