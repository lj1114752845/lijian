import { request } from './http'

export interface VitalSign {
  id: string
  cureNo: string
  recordTime: string
  groupId?: string | null
  temperature?: number | null
  temperature2?: number | null
  tempRoute?: string | null
  slotStatus?: string | null
  pulse?: number | null
  respiration?: number | null
  heartRate?: number | null
  painScore?: number | null
  painScoreAfter?: number | null
  sbp?: number | null
  dbp?: number | null
  remark?: string | null
  createName?: string | null
  extras?: VitalDayValue[]
}

export interface VitalDayValue {
  code: string
  value?: string | null
  value1?: string | null
}

export interface VitalDay {
  id: string
  cureNo: string
  recordDate: string
  groupId?: string | null
  values?: VitalDayValue[]
}

export type VitalGroupKind = 'SLOT' | 'BP' | 'DAY'

export interface VitalGroup {
  groupId: string
  kind: VitalGroupKind
  recordTime: string
  createTime?: string | null
  createName?: string | null
  summary: string
  latest?: boolean
  /** SLOT：归桶时点；日级查询回填用 */
  hour?: number | null
  temperature?: number | null
  temperature2?: number | null
  tempRoute?: string | null
  slotStatus?: string | null
  pulse?: number | null
  respiration?: number | null
  heartRate?: number | null
  sbp?: number | null
  dbp?: number | null
  painScore?: number | null
  /** DAY：按配置 code */
  values?: VitalDayValue[]
  /** SLOT 录入模式：ROUTINE|FREE|H24；老数据为空 */
  entryMode?: string | null
}

export interface TempSheetSlotDto {
  hour: number
  /** 该组真实记录时间（本地 yyyy-MM-ddTHH:mm:ss）；同格多组时每组一行 */
  recordedAt?: string | null
  groupId?: string | null
  status?: string
  temperature?: number | null
  temperature2?: number | null
  tempRoute?: string | null
  pulse?: number | null
  respiration?: number | null
  heartRate?: number | null
  painScore?: number | null
  painScoreAfter?: number | null
  sbp?: number | null
  dbp?: number | null
  slotGroupCount?: number
  bpGroupCount?: number
  /** 该时点最新扩充项值，保存后回显用 */
  extras?: VitalDayValue[]
}

/** 对齐后端 TempSheetWeekVo；宿主再映射为 ITemperatureChartData */
export interface TempSheetWeekDto {
  header?: {
    hospitalName?: string
    patientName?: string
    ageText?: string
    gender?: string
    wardName?: string
    bedNo?: string
    inpatientNo?: string
  }
  days: Array<{
    date: string
    hospitalDay?: number | null
    postOpDay?: number | null
    values?: VitalDayValue[]
    stool?: string | null
    urineVolumeMl?: number | null
    weightKg?: number | null
    weightNote?: string | null
    heightCm?: number | null
    intakeMl?: number | null
    outputMl?: number | null
    drainageMl?: number | null
    allergyDrugs?: string | null
    /** 血压底栏固定 2 条：[00,12) / [12,24)，空区间为空值 */
    bpReadings: Array<{ sbp?: number | null; dbp?: number | null; recordedAt?: string | null }>
    slots?: TempSheetSlotDto[]
    dayGroupCount?: number
  }>
  events?: Array<{ date: string; hour: number; text: string }>
  weekStart?: string
  /** 本次住院入院日 yyyy-MM-dd；分页锚点 */
  admitDate?: string
  /** 手术日 yyyy-MM-dd（由手术任务计划时间推算） */
  surgeryDate?: string
  /** 从入院日起的体温单页码，0=第1页 */
  pageIndex?: number
  /** 可编辑滑动窗（小时），来自系统配置 VITAL/EDIT_WINDOW_HOURS */
  editWindowHours?: number
  /** ISO-8601：早于此时刻的时点不可改 */
  editNotBefore?: string
  /** 血压每日档数（= 体征曲线时点数） */
  bpTimesPerDay?: number
  /** 血压时点（小时）= 体征曲线 2/6/10/14/18/22 */
  bpHours?: number[]
  /** 录入模式（启用项，按 sort_order 排序；第一个为默认） */
  entryModes?: Array<{ code: string; name: string }>
  tables?: Record<string, unknown>
}

export function fetchVitalWeek(
  cureNo: string,
  startDate: string,
): Promise<TempSheetWeekDto> {
  const q = new URLSearchParams()
  q.set('cureNo', cureNo)
  q.set('startDate', startDate)
  return request(`/vitals/week?${q}`)
}

export function fetchVitalGroups(params: {
  cureNo: string
  kind: VitalGroupKind
  date: string
  hour?: number | null
  minute?: number | null
}): Promise<VitalGroup[]> {
  const q = new URLSearchParams()
  q.set('cureNo', params.cureNo)
  q.set('kind', params.kind)
  q.set('date', params.date)
  if (params.hour != null) q.set('hour', String(params.hour))
  if (params.minute != null) q.set('minute', String(params.minute))
  return request(`/vitals/groups?${q}`)
}

export function createVital(body: Record<string, unknown>): Promise<VitalSign> {
  return request('/vitals', { method: 'POST', body: JSON.stringify(body) })
}

export function upsertVitalDay(body: Record<string, unknown>): Promise<VitalDay> {
  return request('/vitals/day', { method: 'PUT', body: JSON.stringify(body) })
}

/** 日项目目录（启用项：控件/数据源/布局） */
export type VitalDayItemSource = 'HAND' | 'IO_SHEET' | 'ALLERGY'
export type VitalDayItemWidget = 'NUMBER' | 'TEXT' | 'SUGGEST'
export type VitalDayItemSpan = 'HALF' | 'FULL'

export interface VitalDayItem {
  code: string
  name: string
  source: VitalDayItemSource | string
  unit?: string | null
  sortOrder: number
  widget?: VitalDayItemWidget | string
  span?: VitalDayItemSpan | string
  suggestOptions?: string[] | null
  /** 体温单底栏槽；空则不进标准底栏 */
  chartKey?: string | null
  /** 可选保留键；IO 主路径 EXTRACT.IO_LINE */
  mapping?: string | null
  valueMin?: number | null
  valueMax?: number | null
}

export type VitalSignKind = 'CHART' | 'EXTRA'

export interface VitalSignItem {
  code: string
  name: string
  kind: VitalSignKind | string
  unit?: string | null
  valueMin?: number | null
  valueMax?: number | null
  sortOrder: number
  enabled?: number
}

export function fetchVitalDayItems(): Promise<VitalDayItem[]> {
  return request('/lookups/vital-day-items')
}

export function fetchVitalSignItems(): Promise<VitalSignItem[]> {
  return request('/lookups/vital-sign-items')
}

export function fetchAllergySuggest(cureNo: string): Promise<{ allergyDrugs: string }> {
  return request(`/vitals/allergy-suggest?cureNo=${encodeURIComponent(cureNo)}`)
}

/** 主表时间窗列表；勾选合计由前端算 */
export interface VitalIoLine {
  recordId: string
  sheetCode: string
  status: number
  bizTime?: string | null
  createName?: string | null
  intakeMl?: number | null
  outputMl?: number | null
  urineMl?: number | null
  stool?: string | null
  drainageMl?: number | null
  defaultSelected?: boolean
}

export interface VitalIoList {
  sheetCode: string
  from: string
  to: string
  lines: VitalIoLine[]
  intakeMl?: number | null
  outputMl?: number | null
  urineVolumeMl?: number | null
  stool?: string | null
  drainageMl?: number | null
}

export function fetchIoFromSheet(params: {
  cureNo: string
  date?: string
  from?: string
  to?: string
}): Promise<VitalIoList> {
  const q = new URLSearchParams()
  q.set('cureNo', params.cureNo)
  if (params.date) q.set('date', params.date)
  if (params.from) q.set('from', params.from)
  if (params.to) q.set('to', params.to)
  return request(`/vitals/io-from-sheet?${q}`)
}
