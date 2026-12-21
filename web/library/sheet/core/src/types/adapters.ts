/**
 * 宿主注入能力（纯库模式：配置 JSON 直接传入、数据经 exportJSON/importJSON 进出，
 * 引擎本身无任何网络/存储交互，API 执行能力由宿主注入）。
 */

import type { SheetConfigData } from './config'
import type { FieldValue, RecordData } from './record'

/** API 执行器（脚本内 utils.api.get/post 的实际实现，由宿主注入；本程序不执行任何 API） */
export interface ApiExecutor {
  get(url: string): Promise<unknown>
  post(url: string, data?: unknown): Promise<unknown>
}

/** 服务器 SQL 执行上下文：特殊参数快照，供宿主实现替换 SQL 中的 @Item/@Sheet/$Param */
export interface ServerSqlContext {
  /** 外部参数（$Param.*） */
  params: Record<string, unknown>
  /** 当前文书字段快照（@Item.字段码） */
  fields: Record<string, FieldValue>
  /** 跨文书数据（@Sheet.字段） */
  crossSheetData: CrossSheetData
}

/**
 * 服务器 SQL 执行器（optionSource / preload 为 SerSQL 时由宿主注入）。
 * 宿主负责在服务器执行 SQL（含特殊参数替换），返回行对象数组。
 */
export interface ServerSqlExecutor {
  query(sql: string, context: ServerSqlContext): Promise<Record<string, unknown>[]>
}

/**
 * TableSheet 按需加载上下文（组件自己拉子模板/行数据时传给宿主）。
 * 不随父单打开接口预带 subSheets。
 */
export interface TableSheetLoadContext {
  /** 父文书模板编码 */
  parentSheetCode: string
  /** 父项 code（controlType=TableSheet） */
  parentItemCode: string
  /** 子文书模板编码（ext.childSheetCode） */
  childSheetCode: string
  patientId?: string | null
  visitId?: string | null
  /** 当前 $Param（与父单一致，便于宿主拼查询） */
  params: Record<string, unknown>
}

/**
 * TableSheet 数据源（与 SerSQL 同级：由宿主注入，core 不发 HTTP）。
 * - loadConfig：拉子文书启用版完整模板
 * - loadRecords：按父项 value 里的 id 列表打开子记录（顺序对齐；缺失为 null）
 */
export interface TableSheetDataSource {
  loadConfig(sheetCode: string, context: TableSheetLoadContext): Promise<SheetConfigData>
  loadRecords(
    ids: string[],
    context: TableSheetLoadContext,
  ): Promise<Array<RecordData | null>>
}

/**
 * 子文书列表项（仅元信息，不含 items）。
 * 配置态搜索用；完整模板经 ChildSheetSource.loadConfig 按需拉取。
 */
export interface ChildSheetInfo {
  code: string
  name: string
  category?: string | null
}

/**
 * 配置态子文书源（宿主注入；勿整包传完整 SheetConfigData）。
 * - search：按 code / name 关键字检索列表（可空关键字返回默认页）
 * - loadConfig：选中或插入后再拉完整模板（含 items）
 */
export interface ChildSheetSource {
  search(keyword: string): Promise<ChildSheetInfo[]> | ChildSheetInfo[]
  loadConfig(sheetCode: string): Promise<SheetConfigData>
}

/** 跨文书数据：{ [文书编码]: { [字段码]: FieldValue | null } }，脚本 @Sheet.字段 从此读取 */
export type CrossSheetData = Record<string, Record<string, FieldValue | null>>

/** 用户确认回调（脚本内 utils.confirm） */
export type ConfirmHandler = (message: string) => Promise<boolean>
