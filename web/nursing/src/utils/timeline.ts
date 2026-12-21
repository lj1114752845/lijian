/** 病区时间轴展示层：类别中文/配色、状态文案、日期与时间格式化。 */
import type { TimelineItem } from '../api/timeline'

export type TimelineMode = 'nurse' | 'bedside'

export interface TimelineCategoryMeta {
  label: string
  /** chip 左侧色条与类别文字颜色 */
  color: string
}

/** 护理任务类型（后端 task_type）。 */
const NURSE_CATEGORIES: Record<string, TimelineCategoryMeta> = {
  his_task: { label: '临床任务', color: '#1971c2' },
  his_surgery_notice: { label: '手术通知', color: '#e8590c' },
  patrol: { label: '巡视', color: '#0ca678' },
  sheet: { label: '文书', color: '#7048e8' },
}

/** 床旁作业种类（后端 work_kind）。 */
const BEDSIDE_CATEGORIES: Record<string, TimelineCategoryMeta> = {
  MED_ORAL: { label: '口服', color: '#1971c2' },
  MED_INJECT: { label: '注射', color: '#1971c2' },
  INFUSION: { label: '输液', color: '#0c8599' },
  SKIN: { label: '皮试', color: '#e8590c' },
  SPECIMEN: { label: '标本', color: '#7048e8' },
  CARE_OP: { label: '护理治疗', color: '#2f9e44' },
  CARE_OP_SCAN: { label: '治疗·器具', color: '#2b8a3e' },
}

export function timelineCategoryMeta(mode: TimelineMode, category: string | null | undefined): TimelineCategoryMeta {
  const key = (category ?? '').trim()
  const map = mode === 'nurse' ? NURSE_CATEGORIES : BEDSIDE_CATEGORIES
  return map[key] ?? map[key.toUpperCase()] ?? { label: key || '—', color: '#868e96' }
}

export function timelineStatusLabel(mode: TimelineMode, status: number | null | undefined): string {
  if (status == null) return '—'
  if (status === -1) return mode === 'nurse' ? '待办' : '未完成'
  if (status === 1) return '已完成'
  if (status === 2) return '已取消'
  if (status === 3) return mode === 'nurse' ? '已取消' : '执行中作废'
  if (status === 4) return '已执行作废'
  if (status === 5) return '未执行'
  if (status === 6) return '无需执行'
  return String(status)
}

/** 终态样式：已完成淡出、作废类划线。 */
export function timelineChipTone(status: number | null | undefined): 'pending' | 'done' | 'cancelled' {
  if (status === 1) return 'done'
  if (status === 2 || status === 3 || status === 4) return 'cancelled'
  return 'pending'
}

/** 窗口起点（服务器返回的整点）；非法/缺失时退回本地当前小时整点。 */
export function timelineStartMs(startTime: string | null | undefined): number {
  const ms = startTime ? new Date(startTime).getTime() : NaN
  if (!Number.isNaN(ms)) return Math.floor(ms / 3600000) * 3600000
  const now = new Date()
  now.setMinutes(0, 0, 0)
  return now.getTime()
}

export function formatClock(raw: string | null | undefined): string {
  const text = (raw ?? '').trim()
  if (!text) return '未排期'
  const d = new Date(text)
  if (Number.isNaN(d.getTime())) return text
  return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
}

/** 列：任务实际占用的整点小时；未排期任务单列。 */
export interface TimelineColumn {
  /** 列 key：小时整点毫秒字符串，未排期为 'none' */
  key: string
  /** 列头主文案：HH:00 / 未排期 */
  label: string
  /** 列头日期 MM-dd，仅首列或跨天时给出 */
  dateLabel: string
  /** 是否当前小时 */
  current: boolean
}

/** 病人行：按列 key 索引的单元格。 */
export interface TimelineRow {
  key: string
  cureNo: string
  bedNo: string
  patientName: string
  cells: Record<string, TimelineItem[]>
}

export interface TimelineBoard {
  columns: TimelineColumn[]
  rows: TimelineRow[]
}

const HOUR_MS = 3600000

function pad2(n: number): string {
  return String(n).padStart(2, '0')
}

/**
 * 按病人聚合并生成时间轴：
 * - 列只取 items 实际占用的整点小时（并集升序），无任务的小时不展示；
 * - planTime 为空/非法落「未排期」列（固定在最前）；
 * - 首列和跨天列头带 MM-dd 日期。
 */
export function buildTimelineBoard(items: TimelineItem[], startTime?: string | null): TimelineBoard {
  const currentHour = timelineStartMs(startTime)
  const rowMap = new Map<string, TimelineRow>()
  const hours = new Set<number>()
  let hasUnscheduled = false

  for (const item of items) {
    const rowKey = (item.cureNo || item.id).trim()
    let row = rowMap.get(rowKey)
    if (!row) {
      row = {
        key: rowKey,
        cureNo: item.cureNo,
        bedNo: (item.bedNo ?? '').trim(),
        patientName: (item.patientName ?? '').trim(),
        cells: {},
      }
      rowMap.set(rowKey, row)
    }
    const at = (item.planTime ?? '').trim()
    const t = at ? new Date(at).getTime() : NaN
    let colKey: string
    if (Number.isNaN(t)) {
      colKey = 'none'
      hasUnscheduled = true
    } else {
      const hourMs = Math.floor(t / HOUR_MS) * HOUR_MS
      colKey = String(hourMs)
      hours.add(hourMs)
    }
    const cell = row.cells[colKey]
    if (cell) cell.push(item)
    else row.cells[colKey] = [item]
  }

  const columns: TimelineColumn[] = []
  if (hasUnscheduled) {
    columns.push({ key: 'none', label: '未排期', dateLabel: '', current: false })
  }
  let prevDay = ''
  for (const hourMs of [...hours].sort((a, b) => a - b)) {
    const d = new Date(hourMs)
    const day = `${d.getFullYear()}-${d.getMonth()}-${d.getDate()}`
    const firstOfDay = day !== prevDay
    prevDay = day
    columns.push({
      key: String(hourMs),
      label: `${pad2(d.getHours())}:00`,
      dateLabel: firstOfDay ? `${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}` : '',
      current: hourMs === currentHour,
    })
  }

  const rows = [...rowMap.values()].sort((a, b) => {
    const bed = a.bedNo.localeCompare(b.bedNo, 'zh', { numeric: true })
    if (bed !== 0) return bed
    return a.cureNo.localeCompare(b.cureNo, 'zh')
  })
  return { columns, rows }
}
