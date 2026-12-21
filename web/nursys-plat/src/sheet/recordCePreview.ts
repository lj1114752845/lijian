/**
 * 记录模块 CE 预览：横版表头文档 + 按筛选行填表体（只读展示）。
 * 表 extension.recordPreview=1；配置态只调列宽（保留 colgroup）。
 */
import { isCeBindableControlType } from '@sheet/core'
import type { RecordData, SheetConfigData } from '@sheet/core'
import { buildDefaultHeader } from './defaultHeader'

/** A4 横向（与竖版 794×1123 对调） */
export const RECORD_CE_LANDSCAPE_WIDTH = 1123
export const RECORD_CE_LANDSCAPE_HEIGHT = 794

export const RECORD_CE_EDITOR_OPTIONS: Record<string, unknown> = {
  width: RECORD_CE_LANDSCAPE_WIDTH,
  height: RECORD_CE_LANDSCAPE_HEIGHT,
}

export type RecordPreviewColumn = { code: string; caption: string }

export function recordPreviewColumnsFromConfig(
  config:
    | Pick<SheetConfigData, 'items'>
    | { items: Array<{ code: string; caption?: string | null; controlType: string; sortOrder?: number | null }> },
): RecordPreviewColumn[] {
  return [...(config.items ?? [])]
    .filter((i) => isCeBindableControlType(i.controlType))
    .sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0))
    .map((i) => ({
      code: String(i.code).trim(),
      caption: String(i.caption ?? i.code).trim() || String(i.code),
    }))
    .filter((c) => c.code.length > 0)
}

/**
 * 未配置横版版式时的默认文档。
 * 带默认页眉（`doc.header`，每页重复）：护理记录是横版多页，没有页眉就完全没有病人标识。
 * 占位符由渲染路径的 `fillPlaceholders` 展开。
 */
export function buildDefaultRecordCeDocument(
  sheetName: string,
  columns: RecordPreviewColumn[],
): { header: unknown[]; main: unknown[]; page?: { width: number; height: number } } {
  const cols = columns.filter((c) => c.code)
  const label = (sheetName || '护理记录').trim() || '护理记录'
  const main: unknown[] = []
  if (cols.length === 0) {
    main.push({ value: `（${label} 无可展示字段，请先配置文书项）` })
  } else {
    main.push(buildRecordPreviewHeaderTable(cols))
  }
  return {
    page: { width: RECORD_CE_LANDSCAPE_WIDTH, height: RECORD_CE_LANDSCAPE_HEIGHT },
    header: buildDefaultHeader(),
    main,
  }
}

function buildRecordPreviewHeaderTable(cols: RecordPreviewColumn[]): Record<string, unknown> {
  const contentW = RECORD_CE_LANDSCAPE_WIDTH - 100
  const w = Math.max(60, Math.floor(contentW / cols.length))
  return {
    type: 'table',
    value: '',
    tableToolDisabled: false,
    extension: { recordPreview: 1 },
    colgroup: cols.map(() => ({ width: w })),
    trList: [
      {
        height: 36,
        pagingRepeat: true,
        tdList: cols.map((c) => ({
          colspan: 1,
          rowspan: 1,
          deletable: false,
          value: [{ value: c.caption || c.code }],
        })),
      },
    ],
  }
}

function isRecordPreviewTable(el: unknown): el is Record<string, unknown> {
  if (!el || typeof el !== 'object') return false
  const o = el as Record<string, unknown>
  if (o.type !== 'table') return false
  const ext = o.extension
  if (!ext || typeof ext !== 'object') return false
  return Number((ext as Record<string, unknown>).recordPreview) === 1
}

function readColgroup(table: Record<string, unknown>, colCount: number): Array<{ width: number }> {
  const raw = table.colgroup
  const fallback = Math.max(60, Math.floor((RECORD_CE_LANDSCAPE_WIDTH - 100) / Math.max(1, colCount)))
  if (!Array.isArray(raw) || raw.length === 0) {
    return Array.from({ length: colCount }, () => ({ width: fallback }))
  }
  const widths = raw.map((c) => {
    const w = Number((c as { width?: unknown })?.width)
    return { width: Number.isFinite(w) && w > 0 ? w : fallback }
  })
  if (widths.length === colCount) return widths
  if (widths.length > colCount) return widths.slice(0, colCount)
  while (widths.length < colCount) widths.push({ width: fallback })
  return widths
}

function cellText(details: RecordData['details'] | undefined, code: string): string {
  const cell = details?.[code]
  if (!cell) return ''
  const text = cell.text != null ? String(cell.text).trim() : ''
  if (text) return text
  const value = cell.value != null ? String(cell.value).trim() : ''
  return value
}

function textTd(text: string): Record<string, unknown> {
  return {
    colspan: 1,
    rowspan: 1,
    deletable: false,
    value: [{ value: text }],
  }
}

/**
 * 用筛选出的记录重填表体；保留配置态 colgroup。
 * 无 recordPreview 表时按 columns 重建默认表再填。
 */
export function fillRecordCeDocument(
  baseDoc: unknown,
  columns: RecordPreviewColumn[],
  rows: RecordData[],
): unknown {
  const cols = columns.filter((c) => c.code)
  const cloned = cloneDoc(baseDoc)
  if (cols.length === 0) {
    return cloned ?? buildDefaultRecordCeDocument('护理记录', [])
  }

  const main = ensureMain(cloned)
  let tableIdx = main.findIndex((el) => isRecordPreviewTable(el))
  if (tableIdx < 0) {
    const def = buildDefaultRecordCeDocument('护理记录', cols)
    return fillRecordCeDocument(def, cols, rows)
  }

  const prev = main[tableIdx] as Record<string, unknown>
  const colgroup = readColgroup(prev, cols.length)
  const headerTr = {
    height: 36,
    pagingRepeat: true,
    tdList: cols.map((c) => textTd(c.caption || c.code)),
  }
  const dataTrs = rows.map((r) => ({
    height: 32,
    tdList: cols.map((c) => textTd(cellText(r.details, c.code))),
  }))

  main[tableIdx] = {
    type: 'table',
    value: '',
    tableToolDisabled: true,
    extension: { recordPreview: 1 },
    colgroup,
    trList: [headerTr, ...dataTrs],
  }

  if (!cloned || typeof cloned !== 'object') {
    return {
      page: { width: RECORD_CE_LANDSCAPE_WIDTH, height: RECORD_CE_LANDSCAPE_HEIGHT },
      main,
    }
  }
  const out = cloned as Record<string, unknown>
  if (!out.page || typeof out.page !== 'object') {
    out.page = { width: RECORD_CE_LANDSCAPE_WIDTH, height: RECORD_CE_LANDSCAPE_HEIGHT }
  }
  out.main = main
  return out
}

/** 配置态：有存档用存档；否则按文书项生成默认表（可拖列宽） */
export function resolveRecordCeDocumentForDesigner(
  saved: unknown,
  sheetName: string,
  items: Array<{ code: string; caption?: string | null; controlType: string; sortOrder?: number | null }>,
): unknown {
  const cols = recordPreviewColumnsFromConfig({ items })
  if (hasRecordPreviewTable(saved)) {
    return ensureLandscapePage(cloneDoc(saved) ?? saved)
  }
  return buildDefaultRecordCeDocument(sheetName, cols)
}

function hasRecordPreviewTable(doc: unknown): boolean {
  const main = (doc as { main?: unknown })?.main
  if (!Array.isArray(main)) return false
  return main.some((el) => isRecordPreviewTable(el))
}

function ensureLandscapePage(doc: unknown): unknown {
  if (!doc || typeof doc !== 'object') {
    return {
      page: { width: RECORD_CE_LANDSCAPE_WIDTH, height: RECORD_CE_LANDSCAPE_HEIGHT },
      main: [],
    }
  }
  const o = doc as Record<string, unknown>
  o.page = { width: RECORD_CE_LANDSCAPE_WIDTH, height: RECORD_CE_LANDSCAPE_HEIGHT }
  return o
}

function cloneDoc(doc: unknown): Record<string, unknown> | null {
  if (doc == null) return null
  try {
    return JSON.parse(JSON.stringify(doc)) as Record<string, unknown>
  } catch {
    return null
  }
}

function ensureMain(doc: Record<string, unknown> | null): unknown[] {
  if (!doc) return []
  if (Array.isArray(doc.main)) return doc.main as unknown[]
  doc.main = []
  return doc.main as unknown[]
}
