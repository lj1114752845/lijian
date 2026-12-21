/**
 * TableSheet：父单容器项 + 子文书多行。
 * - 模板项 controlType=TableSheet，ext.childSheetCode
 * - 行 Engine 内可绑字段挂 tempCode，仅当次 CE conceptId
 * - 父项 value = 子记录 id 列表；完整行见 RecordData.subSheets
 */

import type { ControlType, SheetConfigData, SheetItemData } from '../types/config'
import type { FieldValue, RecordData } from '../types/record'
import type { SheetItem } from '../entities/meta/SheetItem'
import type { SheetEngine } from '../engine/sheetEngine'
import { isCeBindableControlType } from '../ce/sanitizeConfig'
import { isHiddenControlType } from '../utils/controlKinds'
import { buildInsertPayloadForItem, sheetControlToCeType } from '../ce/mapping'
import { formRequiredPrefix } from '../ce/requiredMark'
import { isFlagOn } from '../utils/extBool'

/** CE 表格行控件临时 conceptId 前缀（勿与业务 item.code 冲突） */
export const TABLE_SHEET_TEMP_CONCEPT_PREFIX = 'ts_'

/** 与 @hufe921/canvas-editor 默认 options 对齐：A4 宽与页边距 [上,右,下,左] */
export const CE_DEFAULT_PAGE_WIDTH = 794
export const CE_DEFAULT_PAGE_MARGINS = [100, 120, 100, 120] as const

/** 纸张内容区宽度（页宽 − 左右边距） */
export function ceContentWidth(opts?: {
  pageWidth?: number
  margins?: readonly number[] | number[]
}): number {
  const w = opts?.pageWidth ?? CE_DEFAULT_PAGE_WIDTH
  const m = opts?.margins ?? CE_DEFAULT_PAGE_MARGINS
  const right = Number(m[1]) || 0
  const left = Number(m[3]) || 0
  return Math.max(1, Math.floor(w - left - right))
}

/** 列宽均分铺满 totalWidth（默认内容区宽） */
export function equalColgroupFill(
  colCount: number,
  totalWidth?: number,
): Array<{ width: number }> {
  const n = Math.max(1, colCount)
  const total = Math.max(n, totalWidth ?? ceContentWidth())
  const base = Math.floor(total / n)
  const rem = total - base * n
  return Array.from({ length: n }, (_, i) => ({ width: base + (i < rem ? 1 : 0) }))
}

/** 填写态操作列宽（表头=新增，数据行=删除） */
export const TABLE_SHEET_ACTION_COL_WIDTH = 80

/** 操作链接触发色（类按钮：彩字 + 下划线） */
export const TABLE_SHEET_ACTION_ADD_COLOR = '#1677ff'
export const TABLE_SHEET_ACTION_DELETE_COLOR = '#d03050'

/** 操作列文本按钮元素（非 control；点击由宿主读 extension 触发） */
export function buildTableSheetActionLink(input: {
  kind: 'add' | 'delete'
  parentItemCode: string
  rowId?: string
}): Record<string, unknown> {
  const isAdd = input.kind === 'add'
  return {
    value: isAdd ? '新增' : '删除',
    color: isAdd ? TABLE_SHEET_ACTION_ADD_COLOR : TABLE_SHEET_ACTION_DELETE_COLOR,
    underline: true,
    extension: {
      tableSheetAction: input.kind,
      parentItemCode: input.parentItemCode.trim(),
      ...(input.rowId ? { rowId: String(input.rowId).trim() } : {}),
    },
  }
}

export type TableSheetActionHit =
  | { kind: 'add'; parentItemCode: string }
  | { kind: 'delete'; parentItemCode: string; rowId: string }

/** 从 CE 元素 / 单元格 extension 解析操作列点击 */
export function readTableSheetActionFromExtension(ext: unknown): TableSheetActionHit | null {
  if (!ext || typeof ext !== 'object') return null
  const o = ext as Record<string, unknown>
  const parentItemCode = String(o.parentItemCode ?? '').trim()
  if (!parentItemCode) return null
  const kind = String(o.tableSheetAction ?? '')
  if (kind === 'add') return { kind: 'add', parentItemCode }
  if (kind === 'delete') {
    const rowId = String(o.rowId ?? '').trim()
    if (!rowId) return null
    return { kind: 'delete', parentItemCode, rowId }
  }
  return null
}

/**
 * 从文档 colgroup 抽出数据列宽（去掉末尾操作列，若有）。
 * 仅当长度 = 数据列数 或 数据列数+1 时有效。
 */
export function normalizeTableSheetDataColgroup(
  colgroup: Array<{ width: number }> | null | undefined,
  dataColCount: number,
): Array<{ width: number }> | null {
  if (!colgroup?.length || dataColCount <= 0) return null
  const map = (list: Array<{ width: number }>) =>
    list.map((c) => ({ width: Number(c.width) || 120 }))
  if (colgroup.length === dataColCount) return map(colgroup)
  if (colgroup.length === dataColCount + 1) return map(colgroup.slice(0, dataColCount))
  return null
}

export function isTableSheetControlType(controlType: ControlType | string): boolean {
  return controlType === 'TableSheet'
}

/** 引擎内不跑字段脚本 / 不当普通录入项的类型 */
export function isNonFieldControlType(controlType: ControlType | string): boolean {
  return controlType === 'DataSource' || controlType === 'TableSheet'
}

export function readChildSheetCode(
  item: Pick<SheetItemData, 'extProperties'> | SheetItem | null | undefined,
): string | null {
  if (!item) return null
  const ext =
    'ext' in item && item.ext
      ? item.ext
      : ((item as SheetItemData).extProperties ?? null)
  const raw = ext?.childSheetCode
  if (raw == null) return null
  const s = String(raw).trim()
  return s.length ? s : null
}

/**
 * TableSheet 总宽（px）。空 / 未配 / ≤0 → null（铺满表单内容区）。
 */
export function readTableSheetWidth(
  item: Pick<SheetItemData, 'extProperties'> | SheetItem | null | undefined,
): number | null {
  if (!item) return null
  const ext =
    'ext' in item && item.ext
      ? item.ext
      : ((item as SheetItemData).extProperties ?? null)
  const raw = (ext as { tableWidth?: unknown } | null)?.tableWidth
  if (raw == null || raw === '') return null
  const n = Number(raw)
  if (!Number.isFinite(n) || n <= 0) return null
  return Math.round(n)
}

/** 父项 value：子记录 id 列表（逗号分隔，顺序=行序） */
export function encodeSubSheetIds(ids: Array<string | number | null | undefined>): string {
  return ids
    .map((id) => (id == null ? '' : String(id).trim()))
    .filter(Boolean)
    .join(',')
}

export function parseSubSheetIds(value: string | null | undefined): string[] {
  if (value == null || value === '') return []
  return String(value)
    .split(',')
    .map((s) => s.trim())
    .filter(Boolean)
}

export function fieldValueFromSubSheetIds(ids: Array<string | number | null | undefined>): FieldValue {
  const value = encodeSubSheetIds(ids)
  return {
    value: value.length ? value : null,
    text: null,
    additionalText: null,
    score: 0,
  }
}

/**
 * 类 UUID v7：48bit 毫秒 + 随机，32 位小写 hex（无横线）。
 * 与护理服务端 TimeOrderedUuid 同形，供子行本地预生成 id。
 */
export function newRecordId(): string {
  const ms = Date.now()
  const bytes = new Uint8Array(16)
  bytes[0] = (ms / 2 ** 40) & 0xff
  bytes[1] = (ms / 2 ** 32) & 0xff
  bytes[2] = (ms / 2 ** 24) & 0xff
  bytes[3] = (ms / 2 ** 16) & 0xff
  bytes[4] = (ms / 2 ** 8) & 0xff
  bytes[5] = ms & 0xff
  const rand = new Uint8Array(10)
  const webCrypto = (globalThis as { crypto?: { getRandomValues: (a: Uint8Array) => Uint8Array } })
    .crypto
  if (webCrypto && typeof webCrypto.getRandomValues === 'function') {
    webCrypto.getRandomValues(rand)
  } else {
    for (let i = 0; i < rand.length; i++) rand[i] = Math.floor(Math.random() * 256)
  }
  // version 7
  bytes[6] = 0x70 | (rand[0] & 0x0f)
  bytes[7] = rand[1]
  // variant 10xxxxxx
  bytes[8] = 0x80 | (rand[2] & 0x3f)
  for (let i = 0; i < 7; i++) bytes[9 + i] = rand[3 + i]
  return [...bytes].map((b) => b.toString(16).padStart(2, '0')).join('')
}

export function isTableSheetTempConceptId(conceptId: string | null | undefined): boolean {
  const id = conceptId?.trim() ?? ''
  return id.startsWith(TABLE_SHEET_TEMP_CONCEPT_PREFIX)
}

/** 从 CE 文档中收集已插入的 TableSheet 表（extension.parentItemCode） */
export function collectTableSheetParentCodesFromDocument(document: unknown): string[] {
  const out: string[] = []
  const seen = new Set<string>()
  const walk = (node: unknown): void => {
    if (node == null) return
    if (Array.isArray(node)) {
      for (const n of node) walk(n)
      return
    }
    if (typeof node !== 'object') return
    const o = node as Record<string, unknown>
    if (String(o.type ?? '').toLowerCase() === 'table') {
      const ext = o.extension
      if (ext && typeof ext === 'object') {
        const code = String((ext as { parentItemCode?: unknown }).parentItemCode ?? '').trim()
        if (code && !seen.has(code)) {
          seen.add(code)
          out.push(code)
        }
      }
    }
    for (const key of ['value', 'valueList', 'trList', 'tdList', 'main', 'header', 'footer', 'data'] as const) {
      if (key in o) walk(o[key])
    }
  }
  walk(document)
  return out
}

/**
 * 读取文档中某 TableSheet 表的 colgroup（配置态拖拽列宽后填写态重画时保留）。
 * 找不到或列宽无效时返回 null。
 */
export function readTableSheetColgroupFromDocument(
  document: unknown,
  parentItemCode: string,
): Array<{ width: number }> | null {
  const want = parentItemCode.trim()
  if (!want) return null
  let found: Array<{ width: number }> | null = null
  const walk = (node: unknown): void => {
    if (found || node == null) return
    if (Array.isArray(node)) {
      for (const n of node) walk(n)
      return
    }
    if (typeof node !== 'object') return
    const o = node as Record<string, unknown>
    if (String(o.type ?? '').toLowerCase() === 'table') {
      const ext = o.extension
      const code =
        ext && typeof ext === 'object'
          ? String((ext as { parentItemCode?: unknown }).parentItemCode ?? '').trim()
          : ''
      if (code === want && Array.isArray(o.colgroup)) {
        const widths = (o.colgroup as Array<{ width?: unknown }>).map((c) => ({
          width: Number(c?.width) || 0,
        }))
        if (widths.length > 0 && widths.every((c) => c.width > 0)) {
          found = widths
          return
        }
      }
    }
    for (const key of ['value', 'valueList', 'trList', 'tdList', 'main', 'header', 'footer', 'data'] as const) {
      if (key in o) walk(o[key])
    }
  }
  walk(document)
  return found
}

/** 行内可绑字段：生成当次 CE conceptId（不改 item.code） */
export function allocTempCode(rowId: string, itemCode: string): string {
  const row = String(rowId).trim() || 'r'
  const code = String(itemCode).trim() || 'f'
  // 行+字段前缀可辨认；后缀为随机，仅防极端 conceptId 冲突（非确定性复现）
  const webCrypto = (globalThis as { crypto?: { getRandomValues: (a: Uint8Array) => Uint8Array } })
    .crypto
  let suffix: string
  if (webCrypto && typeof webCrypto.getRandomValues === 'function') {
    const buf = new Uint8Array(3)
    webCrypto.getRandomValues(buf)
    suffix = [...buf].map((b) => b.toString(16).padStart(2, '0')).join('')
  } else {
    suffix = Math.floor(Math.random() * 0xffffff)
      .toString(16)
      .padStart(6, '0')
  }
  return `${TABLE_SHEET_TEMP_CONCEPT_PREFIX}${row}_${code}_${suffix}`
}

/**
 * 为表格行 Engine 的可绑项分配 tempCode。
 * 普通单表勿调用。
 */
export function assignTempCodesForRow(engine: SheetEngine, rowId: string): Map<string, string> {
  const map = new Map<string, string>()
  const sheet = engine.getSheet()
  if (!sheet) return map
  for (const item of sheet.getSortedItems()) {
    if (!isCeBindableControlType(item.controlType)) {
      item.tempCode = null
      continue
    }
    const temp = allocTempCode(rowId, item.code)
    item.tempCode = temp
    map.set(item.code, temp)
  }
  return map
}

/** 父单 Form：把子行导出拼进 RecordData.subSheets，并回写 TableSheet 项 id 列表 */
export function composeParentRecordWithSubSheets(
  parent: RecordData,
  subSheets: Record<string, RecordData[]>,
): RecordData {
  const details = { ...parent.details }
  const outSheets: Record<string, RecordData[]> = {}
  for (const [itemCode, rows] of Object.entries(subSheets)) {
    const list = rows ?? []
    outSheets[itemCode] = list
    const ids = list.map((r) => r.record?.id)
    const cell = fieldValueFromSubSheetIds(ids)
    const prev = details[itemCode]
    details[itemCode] = {
      ...cell,
      mappingCode: prev?.mappingCode ?? null,
    }
  }
  return {
    record: parent.record,
    details,
    subSheets: outSheets,
  }
}

/** 设计态 / 空表：仅表头行（无控件） */
export function buildTableSheetHeaderElement(input: {
  /** 子文书可绑项（列），已按 sortOrder */
  columns: Array<{ code: string; caption: string }>
  /**
   * 固定每列宽（仅当未传 colgroup 且不想铺满时使用）。
   * 缺省：按 contentWidth 均分铺满内容区。
   */
  colWidth?: number
  /** 显式列宽（与 columns 对齐）；配置态拖拽后由宿主回写 */
  colgroup?: Array<{ width: number }>
  /** 均分铺满的总宽；缺省 = CE 默认内容区宽 */
  contentWidth?: number
  tableExtension?: Record<string, unknown>
  /**
   * 是否禁用 CE 表格工具（含列宽拖拽）。
   * 配置态默认 false（可拖列宽）；填写态组表请传 true 或走 buildTableSheetElementWithRows。
   * 注意：CE 无「只许拖宽、不许插行列」开关；插/删行列须由宿主命令拦截。
   */
  tableToolDisabled?: boolean
}): Record<string, unknown> {
  const cols = input.columns
  const fallback = 120
  const colgroup =
    input.colgroup && input.colgroup.length === cols.length
      ? input.colgroup.map((c) => ({ width: Number(c.width) || fallback }))
      : input.colWidth != null
        ? cols.map(() => ({ width: input.colWidth! }))
        : equalColgroupFill(cols.length, input.contentWidth)
  return {
    type: 'table',
    value: '',
    // 配置态默认不锁，便于拖拽列宽；填写态由 withRows / withCeFormLockedTables 再锁
    ...(input.tableToolDisabled ? { tableToolDisabled: true } : {}),
    extension: {
      ...(input.tableExtension ?? {}),
      tableSheet: 1,
    },
    colgroup,
    trList: [
      {
        height: 36,
        pagingRepeat: true,
        tdList: cols.map((c) => ({
          colspan: 1,
          rowspan: 1,
          deletable: false,
          value: [
            {
              value: (c.caption || c.code).trim() || c.code,
            },
          ],
        })),
      },
    ],
  }
}

/** 子配置里可进表格列的项（CE 表头/单元格；不含 Hidden） */
export function tableSheetColumnsFromConfig(config: SheetConfigData): SheetItemData[] {
  return [...config.items]
    .filter((i) => isCeBindableControlType(i.controlType))
    .sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0))
}

/**
 * 子配置里可进 `$Data` 列投影的项：可绑列 + Hidden 派生列。
 * Hidden 不进 CE 表头，但落库、跑 dataExpr，可被父单 `$sum`。
 */
export function tableSheetDataColumnsFromConfig(config: SheetConfigData): SheetItemData[] {
  return [...config.items]
    .filter(
      (i) =>
        isCeBindableControlType(i.controlType) || isHiddenControlType(i.controlType),
    )
    .sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0))
}

/**
 * 填写态：表头 + 数据行。
 * 可选末列操作列（预览勿开）：表头格「新增」，各数据行格「删除」。
 * 每格业务控件 conceptId = item.tempCode。
 * 调用前须已对每行 Engine assignTempCodesForRow。
 */
export function buildTableSheetElementWithRows(input: {
  columns: SheetItemData[]
  /** 与 columns 对齐的行；每行提供 rowId + 已分配 tempCode 的 items 快照 */
  rows: Array<{
    rowId: string
    items: Array<{
      code: string
      controlType: ControlType | string
      caption: string
      tempCode: string
      options?: Array<{ value: string; text: string }> | null
      required?: boolean
    }>
  }>
  colWidth?: number
  /** 数据列宽（不含操作列；与 columns 数量一致时生效） */
  colgroup?: Array<{ width: number }>
  /** 无 colgroup 时均分铺满的总宽（含操作列时会先扣操作列宽） */
  contentWidth?: number
  tableExtension?: Record<string, unknown>
  /** 父模板 TableSheet 项 code；操作列 conceptId 依赖它 */
  parentItemCode?: string
  /**
   * 是否带操作列（表头新增 / 行内删除）。
   * 默认：有 parentItemCode 则为 true。预览/只读请传 false。
   */
  includeActionColumn?: boolean
}): Record<string, unknown> {
  const parentItemCode =
    String(input.parentItemCode ?? input.tableExtension?.parentItemCode ?? '').trim() ||
    null
  const includeActionColumn =
    input.includeActionColumn ?? (parentItemCode != null && parentItemCode.length > 0)

  const dataColCount = Math.max(1, input.columns.length)
  const totalWidth = input.contentWidth ?? ceContentWidth()
  const opsW = TABLE_SHEET_ACTION_COL_WIDTH
  const dataTotal =
    includeActionColumn && parentItemCode
      ? Math.max(dataColCount, totalWidth - opsW)
      : totalWidth

  const dataColgroup =
    normalizeTableSheetDataColgroup(input.colgroup, input.columns.length) ??
    (input.colWidth != null
      ? input.columns.map(() => ({ width: input.colWidth! }))
      : equalColgroupFill(input.columns.length, dataTotal))

  const colgroup =
    includeActionColumn && parentItemCode
      ? [...dataColgroup, { width: opsW }]
      : dataColgroup

  const headerTds: unknown[] = input.columns.map((c) => ({
    colspan: 1,
    rowspan: 1,
    deletable: false,
    value: [
      {
        value: (c.caption || c.code).trim() || c.code,
      },
    ],
  }))
  if (includeActionColumn && parentItemCode) {
    headerTds.push({
      colspan: 1,
      rowspan: 1,
      deletable: false,
      extension: { tableSheetAction: 'add', parentItemCode },
      value: [buildTableSheetActionLink({ kind: 'add', parentItemCode })],
    })
  }

  const trList: unknown[] = [
    {
      height: 36,
      pagingRepeat: true,
      tdList: headerTds,
    },
  ]

  for (const row of input.rows) {
    const byCode = new Map(row.items.map((i) => [i.code, i]))
    const tdList: unknown[] = input.columns.map((col) => {
      const cell = byCode.get(col.code)
      if (!cell?.tempCode) {
        return {
          colspan: 1,
          rowspan: 1,
          deletable: false,
          value: [{ value: '' }],
        }
      }
      const payload = buildInsertPayloadForItem({
        code: col.code,
        caption: cell.caption || col.caption,
        controlType: cell.controlType,
        options: cell.options,
        disabled: false,
      })
      const ceType = payload?.type ?? sheetControlToCeType(cell.controlType) ?? 'text'
      const control: Record<string, unknown> = {
        type: ceType,
        conceptId: cell.tempCode,
        placeholder: payload?.placeholder ?? `占位:${col.caption}`,
        value: null,
        underline: true,
        deletable: false,
        extension: {
          fillPlaceholder: '请输入',
          tableSheetItemCode: col.code,
          tableSheetRowId: row.rowId,
        },
      }
      if (payload?.valueSets) control.valueSets = payload.valueSets
      if (payload?.dateFormat) control.dateFormat = payload.dateFormat
      if (payload?.flexDirection) control.flexDirection = payload.flexDirection
      if (cell.required) control.prefix = formRequiredPrefix(true)
      if (ceType === 'text' || ceType === 'select' || ceType === 'date') {
        control.minWidth = 80
      }
      return {
        colspan: 1,
        rowspan: 1,
        deletable: false,
        value: [
          {
            type: 'control',
            value: '',
            control,
          },
        ],
      }
    })
    if (includeActionColumn && parentItemCode) {
      tdList.push({
        colspan: 1,
        rowspan: 1,
        deletable: false,
        extension: { tableSheetAction: 'delete', parentItemCode, rowId: row.rowId },
        value: [
          buildTableSheetActionLink({
            kind: 'delete',
            parentItemCode,
            rowId: row.rowId,
          }),
        ],
      })
    }
    trList.push({
      height: 36,
      extension: { rowId: row.rowId },
      tdList,
    })
  }

  return {
    type: 'table',
    value: '',
    tableToolDisabled: true,
    extension: {
      ...(input.tableExtension ?? {}),
      tableSheet: 1,
      ...(parentItemCode ? { parentItemCode } : {}),
      ...(includeActionColumn && parentItemCode ? { actionColumn: 1 } : {}),
    },
    colgroup,
    trList,
  }
}

/** 从行 Engine 抽组表所需的 item 快照 */
export function snapshotRowItemsForTable(engine: SheetEngine): Array<{
  code: string
  controlType: ControlType | string
  caption: string
  tempCode: string
  options: Array<{ value: string; text: string }> | null
  required: boolean
}> {
  const sheet = engine.getSheet()
  if (!sheet) return []
  const out: Array<{
    code: string
    controlType: ControlType | string
    caption: string
    tempCode: string
    options: Array<{ value: string; text: string }> | null
    required: boolean
  }> = []
  for (const item of sheet.getSortedItems()) {
    if (!isCeBindableControlType(item.controlType)) continue
    if (!item.tempCode) continue
    out.push({
      code: item.code,
      controlType: item.controlType,
      caption: item.caption,
      tempCode: item.tempCode,
      options:
        item.options.length > 0
          ? item.options.map((o) => ({ value: o.value, text: o.text }))
          : item.getStaticOptions().map((o) => ({ value: o.value, text: o.text })),
      // 只认运行时 ui.required（含 uiExpr）；勿 OR 静态 ext.Required，否则盖掉动态非必填
      required: isFlagOn(item.ui.required),
    })
  }
  return out
}

export function findItemByTempCode(engine: SheetEngine, tempCode: string): SheetItem | null {
  const sheet = engine.getSheet()
  if (!sheet) return null
  const key = tempCode.trim()
  for (const item of sheet.items) {
    if (item.tempCode === key) return item
  }
  return null
}
