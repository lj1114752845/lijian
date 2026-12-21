/**
 * TableSheet 会话加载：组件挂载时自行拉子配置 + 行数据（不随父单预加载）。
 */
import type { SheetConfigData } from '../types/config'
import type { RecordData } from '../types/record'
import type { SheetEngineOptions } from '../engine/sheetEngine'
import { SheetEngine } from '../engine/sheetEngine'
import type { TableSheetDataSource, TableSheetLoadContext } from '../types/adapters'
import { logger } from '../utils/logger'
import type { SheetItem } from '../entities/meta/SheetItem'
import {
  assignTempCodesForRow,
  newRecordId,
  parseSubSheetIds,
  readChildSheetCode,
} from './helpers'

export interface TableSheetRowSession {
  /** 与库 id / 父 value 列表一致 */
  rowId: string
  engine: SheetEngine
  /** 打开时是否已从宿主 loadRecords 拿到数据 */
  fromStore: boolean
}

export interface TableSheetSession {
  childSheetCode: string
  config: SheetConfigData
  rows: TableSheetRowSession[]
  context: TableSheetLoadContext
}

export interface LoadTableSheetSessionInput {
  /** 父 Engine 上的 TableSheet 项（读 childSheetCode + value 里的 id 列表） */
  parentItem: SheetItem
  parentSheetCode: string
  /** 宿主实现的配置/记录拉取（必填） */
  dataSource: TableSheetDataSource
  patientId?: string | null
  visitId?: string | null
  externalParams?: Record<string, unknown>
  /** 传给每一行子 Engine 的 host（SerSQL / api 等） */
  rowEngineOptions?: SheetEngineOptions
  /** 加载后是否立刻分配 tempCode（填写 CE 表前需要） */
  assignTempCodes?: boolean
  /**
   * 预载子行（按 record.id 匹配，命中即用、不请求宿主）：
   * 纸面预览等「当前填写态投影」场景传快照 subSheets——未落库的本地预发 id 不再打后端 400，
   * 已落库但保存后又改过的行也显示当前值而非库中旧值。未命中的 id 仍走 dataSource.loadRecords 兜底。
   */
  preloadRows?: RecordData[]
}

/**
 * TableSheet 组件启动：拉子模板 → 按父项 id 列表拉行 → 建行 Engine。
 * preloadRows 命中优先（快照投影，不请求宿主）；未命中 id 走 loadRecords；
 * loadRecords 仍返回 null：视为本地预发 id 的新行（createData + 钉 id）。
 */
export async function loadTableSheetSession(
  input: LoadTableSheetSessionInput,
): Promise<TableSheetSession> {
  if (input.parentItem.controlType !== 'TableSheet') {
    throw new Error(
      `[tableSheet] loadTableSheetSession expects TableSheet item, got ${input.parentItem.controlType}`,
    )
  }
  const childSheetCode = readChildSheetCode(input.parentItem)
  if (!childSheetCode) {
    throw new Error(
      `[tableSheet] item ${input.parentItem.code} missing ext.childSheetCode`,
    )
  }

  const context: TableSheetLoadContext = {
    parentSheetCode: input.parentSheetCode,
    parentItemCode: input.parentItem.code,
    childSheetCode,
    patientId: input.patientId ?? null,
    visitId: input.visitId ?? null,
    params: { ...(input.externalParams ?? {}) },
  }

  const config = await input.dataSource.loadConfig(childSheetCode, context)
  if (!config?.code || !Array.isArray(config.items)) {
    throw new Error(`[tableSheet] loadConfig returned invalid config for ${childSheetCode}`)
  }

  const ids = parseSubSheetIds(input.parentItem.data.value)
  // 按 record.id 对齐，禁止按下标错配（短返回/乱序时会静默盖错行）
  const byId = new Map<string, RecordData>()
  // 预载行优先（快照=当前填写态权威源）；命中 id 不再请求宿主
  for (const rec of input.preloadRows ?? []) {
    const id = rec?.record?.id != null ? String(rec.record.id) : ''
    if (id) byId.set(id, rec)
  }
  const missingIds = ids.filter((id) => !byId.has(String(id)))
  const stored =
    missingIds.length > 0 ? await input.dataSource.loadRecords(missingIds, context) : []
  for (const rec of stored) {
    if (!rec) continue
    const id = rec.record?.id != null ? String(rec.record.id) : ''
    if (id && !byId.has(id)) byId.set(id, rec)
  }
  if (missingIds.length > 0 && stored.filter((r) => r != null).length !== missingIds.length) {
    logger.warn(
      `[tableSheet] loadRecords matched ${stored.filter((r) => r != null).length}/${missingIds.length} ids by record.id`,
    )
  }

  const rows: TableSheetRowSession[] = []
  for (const rowId of ids) {
    const record = byId.get(String(rowId)) ?? null
    const engine = new SheetEngine({ ...(input.rowEngineOptions ?? {}) })
    engine.loadConfig(config)
    if (input.externalParams) {
      await engine.setExternalParams(input.externalParams)
    }
    if (record && record.record) {
      const rec: RecordData = {
        ...record,
        record: { ...record.record, id: rowId, sheetCode: config.code },
      }
      await engine.importJSON(rec)
      rows.push({ rowId, engine, fromStore: true })
    } else {
      await engine.createData(config.code, input.patientId, input.visitId)
      const sheet = engine.getSheet()
      if (sheet) sheet.record.id = rowId
      rows.push({ rowId, engine, fromStore: false })
    }
    if (input.assignTempCodes !== false) {
      assignTempCodesForRow(engine, rowId)
    }
  }

  return { childSheetCode, config, rows, context }
}

export interface AddTableSheetRowInput {
  config: SheetConfigData
  patientId?: string | null
  visitId?: string | null
  externalParams?: Record<string, unknown>
  rowEngineOptions?: SheetEngineOptions
  /** 缺省 newRecordId() */
  rowId?: string
  assignTempCodes?: boolean
}

/** 加行：本地预发 id + createData（不调宿主 load） */
export async function createTableSheetRow(
  input: AddTableSheetRowInput,
): Promise<TableSheetRowSession> {
  const rowId = (input.rowId?.trim() || newRecordId()).trim()
  const engine = new SheetEngine({ ...(input.rowEngineOptions ?? {}) })
  engine.loadConfig(input.config)
  if (input.externalParams) {
    await engine.setExternalParams(input.externalParams)
  }
  await engine.createData(input.config.code, input.patientId, input.visitId)
  const sheet = engine.getSheet()
  if (sheet) sheet.record.id = rowId
  if (input.assignTempCodes !== false) {
    assignTempCodesForRow(engine, rowId)
  }
  return { rowId, engine, fromStore: false }
}
