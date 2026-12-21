/**
 * 护理宿主：周 API / 录入草稿 → temp-chart `ITemperatureChartData`。
 */
import {
  TIME_SLOTS,
  createDefaultLayoutStructure,
  cloneStructure,
  type ITemperatureChartData,
  type ITemperatureBottomData,
  type IVitalRecord,
  type ITemperatureEvent,
  type TemperatureSite,
  type LayoutStructureNode,
  type BottomDayCell,
} from '@lijian/temp-chart-core'

export type { LayoutStructureNode, ITemperatureChartData }

export { TIME_SLOTS, createDefaultLayoutStructure, cloneStructure }

/** 护理 tempRoute → 引擎 temperatureSite */
export function mapTempRoute(route: string | null | undefined): TemperatureSite | undefined {
  const r = (route ?? '').trim().toLowerCase()
  if (r === 'oral') return 'oral'
  if (r === 'axillary' || r === 'axilla') return 'axilla'
  if (r === 'rectal' || r === 'rectum') return 'rectum'
  return undefined
}

/** 时钟小时 → 4 小时格索引（0..5）；标签 2/6/10/14/18/22 是格子中心 */
export function hourToSlot(hour: number): number {
  const h = ((Math.floor(hour) % 24) + 24) % 24
  return Math.floor(h / 4)
}

/** 后端本地时间串（yyyy-MM-ddTHH:mm[:ss]）→ 0–24 小时（含分钟小数） */
export function timeOfDayFromText(raw: string | null | undefined): number | undefined {
  const s = (raw ?? '').trim()
  if (!s) return undefined
  const m = /T(\d{2}):(\d{2})/.exec(s) ?? /(\d{2}):(\d{2})/.exec(s)
  if (!m) return undefined
  const h = Number(m[1])
  const mi = Number(m[2])
  if (!Number.isFinite(h) || !Number.isFinite(mi)) return undefined
  return (h % 24) + mi / 60
}

/** 0–24 小时（含分钟小数）→ HH:mm */
export function formatTimeOfDay(t: number): string {
  const total = Math.round(t * 60)
  const h = Math.floor(total / 60) % 24
  const m = total % 60
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`
}

/** 记录时间序键：按分钟；无真实时刻回落到格中心标签。 */
export function minuteKeyOf(v: IVitalRecord): number {
  const minutes =
    v.timeOfDay != null && Number.isFinite(v.timeOfDay)
      ? Math.round(v.timeOfDay * 60)
      : (TIME_SLOTS[v.slot] ?? 0) * 60
  return v.dayIndex * 1440 + minutes
}

function fmtYmd(d: Date): string {
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}

function addDays(dateStr: string, delta: number): string {
  const d = new Date(`${dateStr}T00:00:00`)
  if (!Number.isFinite(d.getTime())) return ''
  d.setDate(d.getDate() + delta)
  return fmtYmd(d)
}

function emptyPatient(): ITemperatureChartData['patient'] {
  return {
    name: '',
    gender: '',
    age: '',
    department: '',
    bed: '',
    admissionDate: '',
    hospitalNumber: '',
    hospitalName: '',
  }
}

export function emptyChartData(): ITemperatureChartData {
  return {
    patient: emptyPatient(),
    vitals: [],
    events: [],
    bottom: {},
  }
}

/** 解析布局 JSON；非法则回落默认树 */
export function parseLayoutStructure(raw: unknown): LayoutStructureNode {
  if (!raw || typeof raw !== 'object') return createDefaultLayoutStructure()
  const n = raw as LayoutStructureNode
  if (typeof n.id !== 'string' || typeof n.type !== 'string') {
    return createDefaultLayoutStructure()
  }
  return cloneStructure(n)
}

type WeekDayDto = {
  date: string
  hospitalDay?: number | null
  postOpDay?: number | null
  stool?: string | null
  urineVolumeMl?: number | null
  weightKg?: number | null
  weightNote?: string | null
  heightCm?: number | null
  intakeMl?: number | null
  outputMl?: number | null
  drainageMl?: number | null
  allergyDrugs?: string | null
  bpReadings: Array<{ sbp?: number | null; dbp?: number | null }>
  slots?: Array<{
    hour: number
    /** 真实时间（本地 yyyy-MM-ddTHH:mm:ss） */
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
    sbp?: number | null
    dbp?: number | null
    extras?: Array<{ code: string; value?: string | null; value1?: string | null }>
  }>
}

type WeekDtoLike = {
  header?: Record<string, unknown> | null
  days?: WeekDayDto[]
  events?: Array<{ date: string; hour: number; text: string; recordedAt?: string | null }>
  admitDate?: string
  surgeryDate?: string
}

function headerStr(h: Record<string, unknown>, k: string): string {
  const v = h[k]
  return typeof v === 'string' ? v : ''
}

/** 血压底栏固定 2 条：[00,12) / [12,24)，由 bpReadings 提供。 */
function bloodPressureParts(day: WeekDayDto): string[] {
  const parts = day.bpReadings.slice(0, 2).map((r) =>
    formatBp(asFiniteNumber(r.sbp), asFiniteNumber(r.dbp)) ?? '',
  )
  while (parts.length < 2) parts.push('')
  return parts
}

function setBottomCell(
  bottom: ITemperatureBottomData,
  key: keyof ITemperatureBottomData,
  dayIndex: number,
  value: BottomDayCell | null | undefined,
  opts?: { clearEmpty?: boolean },
) {
  if (value == null || value === '') {
    if (opts?.clearEmpty) {
      const row = bottom[key]
      if (row && typeof row === 'object') {
        delete (row as Record<number, BottomDayCell>)[dayIndex]
      }
    }
    return
  }
  const row = (bottom[key] ??= {}) as Record<number, BottomDayCell>
  row[dayIndex] = value
}

function formatBp(sbp?: number | null, dbp?: number | null): string | null {
  if (sbp == null && dbp == null) return null
  if (sbp != null && dbp != null) return `${sbp}/${dbp}`
  if (sbp != null) return `${sbp}/`
  return `/${dbp}`
}

function asFiniteNumber(v: unknown): number | undefined {
  if (typeof v === 'number' && Number.isFinite(v)) return v
  if (typeof v === 'string' && v.trim() !== '') {
    const n = Number(v)
    if (Number.isFinite(n)) return n
  }
  return undefined
}

function formatWeight(kg?: number | null, note?: string | null): string | null {
  const n = (note ?? '').trim()
  if (kg != null && n) return `${kg}(${n})`
  if (kg != null) return String(kg)
  if (n) return n
  return null
}

/** Week API → ITemperatureChartData */
export function weekApiToChartData(dto: unknown): ITemperatureChartData {
  const raw = (dto && typeof dto === 'object' ? dto : {}) as WeekDtoLike
  const header = (raw.header ?? {}) as Record<string, unknown>
  const days = Array.isArray(raw.days) ? raw.days : []
  const weekDates = days.map((d) => d.date)

  let admissionDate = typeof raw.admitDate === 'string' ? raw.admitDate.trim() : ''
  let surgeryDate =
    typeof raw.surgeryDate === 'string' && raw.surgeryDate.trim()
      ? raw.surgeryDate.trim()
      : undefined
  for (const d of days) {
    if (!admissionDate && d.hospitalDay != null && d.hospitalDay >= 1) {
      admissionDate = addDays(d.date, -(d.hospitalDay - 1))
    }
    if (surgeryDate == null && d.postOpDay != null) {
      surgeryDate = addDays(d.date, -d.postOpDay)
    }
  }

  const patient = {
    name: headerStr(header, 'patientName'),
    gender: headerStr(header, 'gender'),
    age: headerStr(header, 'ageText'),
    department: headerStr(header, 'wardName'),
    bed: headerStr(header, 'bedNo'),
    admissionDate,
    hospitalNumber: headerStr(header, 'inpatientNo'),
    hospitalName: headerStr(header, 'hospitalName'),
  }

  const vitals: IVitalRecord[] = []
  const bottom: ITemperatureBottomData = {}

  days.forEach((day, dayIndex) => {
    if (dayIndex >= 7) return
    setBottomCell(bottom, 'stool', dayIndex, day.stool?.trim() || null)
    setBottomCell(
      bottom,
      'urine',
      dayIndex,
      day.urineVolumeMl != null ? String(day.urineVolumeMl) : null,
    )
    setBottomCell(
      bottom,
      'intake',
      dayIndex,
      day.intakeMl != null ? String(day.intakeMl) : null,
    )
    setBottomCell(
      bottom,
      'output',
      dayIndex,
      day.outputMl != null ? String(day.outputMl) : null,
    )
    setBottomCell(bottom, 'height', dayIndex, day.heightCm != null ? String(day.heightCm) : null)
    setBottomCell(bottom, 'weight', dayIndex, formatWeight(day.weightKg, day.weightNote))
    setBottomCell(
      bottom,
      'drainage',
      dayIndex,
      day.drainageMl != null ? String(day.drainageMl) : null,
    )
    setBottomCell(bottom, 'allergy', dayIndex, day.allergyDrugs?.trim() || null)

    const bpParts = bloodPressureParts(day)
    if (bpParts.some((x) => x)) {
      setBottomCell(bottom, 'bloodPressure', dayIndex, bpParts)
    }

    // 同格多组全部保留，按真实时间落点（不再每格只取一条）
    const slots = Array.isArray(day.slots) ? day.slots : []
    for (const s of slots) {
      const temperature = asFiniteNumber(s.temperature)
      const temperature2 = asFiniteNumber(s.temperature2)
      const pulse = asFiniteNumber(s.pulse)
      const respiration = asFiniteNumber(s.respiration)
      const heartRate = asFiniteNumber(s.heartRate)
      const painScore = asFiniteNumber(s.painScore)
      const sbp = asFiniteNumber(s.sbp)
      const dbp = asFiniteNumber(s.dbp)
      const hasVital =
        temperature != null ||
        temperature2 != null ||
        pulse != null ||
        respiration != null ||
        heartRate != null ||
        painScore != null ||
        sbp != null ||
        dbp != null ||
        !!(s.tempRoute && String(s.tempRoute).trim()) ||
        !!(s.status && s.status !== 'none')
      if (!hasVital) continue
      const slot = hourToSlot(s.hour)
      const timeOfDay =
        timeOfDayFromText(s.recordedAt) ?? (TIME_SLOTS[slot] ?? 0)
      const status = (s.status ?? 'none').trim()
      vitals.push({
        dayIndex,
        slot,
        timeOfDay,
        temperature,
        temperature2,
        temperatureSite: mapTempRoute(s.tempRoute),
        pulse,
        heartRate,
        respiration,
        pain: painScore,
        status: status && status !== 'none' ? status : undefined,
      })
    }
  })

  const events: ITemperatureEvent[] = []
  for (const e of raw.events ?? []) {
    const dayIndex = weekDates.indexOf(e.date)
    if (dayIndex < 0 || dayIndex >= 7) continue
    const timeOfDay = timeOfDayFromText(e.recordedAt)
    events.push({
      dayIndex,
      slot: hourToSlot(e.hour),
      timeOfDay,
      label: e.text,
      time:
        timeOfDay != null
          ? formatTimeOfDay(timeOfDay)
          : `${String(e.hour).padStart(2, '0')}:00`,
    })
  }

  const data: ITemperatureChartData = {
    patient,
    weekDates: weekDates.length ? weekDates : undefined,
    vitals,
    events,
    bottom,
  }
  if (surgeryDate) data.surgeryDate = surgeryDate
  // 保证底栏行键存在（有字段无值仍显示）
  ensureBottomKeys(data.bottom, days.length > 0)
  return data
}

function ensureBottomKeys(bottom: ITemperatureBottomData, hasDays: boolean) {
  if (!hasDays) return
  const keys: Array<keyof ITemperatureBottomData> = [
    'stool',
    'bloodPressure',
    'height',
    'weight',
    'intake',
    'output',
    'urine',
    'drainage',
    'allergy',
  ]
  for (const k of keys) {
    if (!Object.prototype.hasOwnProperty.call(bottom, k)) {
      bottom[k] = {}
    }
  }
}

export type VitalSlotDraft = {
  slotStatus?: string | null
  temperature?: number | null
  temperature2?: number | null
  tempRoute?: string | null
  pulse?: number | null
  respiration?: number | null
  heartRate?: number | null
  painScore?: number | null
  sbp?: number | null
  dbp?: number | null
}

export type VitalBpDraft = {
  sbp?: number | null
  dbp?: number | null
}

export type VitalDayDraft = {
  /** code → 主值 */
  values?: Record<string, string>
  /** code → 附属（如体重备注） */
  value1?: Record<string, string>
}

export type VitalDayItemBind = {
  code: string
  chartKey?: string | null
}

function chartBindKey(item: VitalDayItemBind): string {
  const k = (item.chartKey || '').trim().toLowerCase()
  return k || item.code.toLowerCase()
}

/**
 * 把当前选中日/时点草稿叠到图表数据上（深拷贝）。
 * date 为周内 ISO 日；dayIndex 由 weekDates 定位。
 */
export function mergeDraftIntoChartData(
  base: ITemperatureChartData,
  opts: {
    weekDates: string[]
    date: string | null
    hour: number | null
    slot: VitalSlotDraft
    day: VitalDayDraft
    /** 当前时点分钟（自由时间用；常规/24小时为 0） */
    minute?: number
    /** 当日已存血压（2 个区间：[00,12) / [12,24)） */
    bpByBucket?: Record<number, VitalBpDraft>
    /** 日项目配置：用 chartKey||code 写底栏 */
    dayItems?: VitalDayItemBind[]
  },
): ITemperatureChartData {
  const date = opts.date?.trim()
  if (!date || !opts.weekDates.length) return base

  const dayIndex = opts.weekDates.indexOf(date)
  if (dayIndex < 0 || dayIndex >= 7) return base

  const next: ITemperatureChartData = JSON.parse(JSON.stringify(base)) as ITemperatureChartData
  next.bottom = next.bottom ?? {}
  ensureBottomKeys(next.bottom, true)

  const d = opts.day
  const clear = { clearEmpty: true } as const
  const vals = d.values
  const notes = d.value1
  if (vals && opts.dayItems?.length) {
    for (const item of opts.dayItems) {
      const key = chartBindKey(item) as keyof ITemperatureBottomData
      const raw = (vals[item.code] ?? '').trim()
      const note = (notes?.[item.code] ?? '').trim()
      if (key === 'weight') {
        const kg = raw === '' ? null : Number(raw)
        setBottomCell(
          next.bottom,
          'weight',
          dayIndex,
          formatWeight(Number.isFinite(kg as number) ? (kg as number) : null, note || null),
          clear,
        )
      } else {
        setBottomCell(next.bottom, key, dayIndex, raw || null, clear)
      }
    }
  }

  // 血压：只有当前草稿录了血压才覆盖对应半天段，空草稿保留已存值；
  // 未在编辑时点（hour 为空）不得改动血压，避免 IO 汇总等路径清空底栏。
  if (opts.hour != null) {
    const draftBucket = opts.hour >= 12 ? 1 : 0
    const hasDraftBp = opts.slot.sbp != null || opts.slot.dbp != null
    const bpParts = [0, 1].map((bucket) => {
      const draft =
        hasDraftBp && bucket === draftBucket
          ? { sbp: opts.slot.sbp, dbp: opts.slot.dbp }
          : opts.bpByBucket?.[bucket]
      return draft ? formatBp(draft.sbp, draft.dbp) ?? '' : ''
    })
    setBottomCell(
      next.bottom,
      'bloodPressure',
      dayIndex,
      bpParts.some((x) => x) ? bpParts : null,
      clear,
    )
  }

  if (opts.hour != null) {
    const slot = hourToSlot(opts.hour)
    const timeOfDay = opts.hour + (opts.minute ?? 0) / 60
    const timeKey = dayIndex * 1440 + Math.round(timeOfDay * 60)
    const s = opts.slot
    const status = (s.slotStatus ?? 'none').trim()
    const prev = (next.vitals ?? []).find(
      (v) => v.dayIndex === dayIndex && minuteKeyOf(v) === timeKey,
    )
    // 表单 null = 未填/清空预览；有值才覆盖，避免空草稿冲掉已保存点
    const pick = (draft: number | null | undefined, saved?: number) =>
      draft != null ? draft : saved
    const rec: IVitalRecord = {
      dayIndex,
      slot,
      timeOfDay,
      temperature: pick(s.temperature, prev?.temperature),
      temperature2: pick(s.temperature2, prev?.temperature2),
      temperatureSite:
        mapTempRoute(s.tempRoute) ?? prev?.temperatureSite,
      pulse: pick(s.pulse, prev?.pulse),
      heartRate: pick(s.heartRate, prev?.heartRate),
      respiration: pick(s.respiration, prev?.respiration),
      pain: pick(s.painScore, prev?.pain),
      status:
        status && status !== 'none'
          ? status
          : s.slotStatus === 'none'
            ? undefined
            : prev?.status,
    }
    next.vitals = (next.vitals ?? []).filter(
      (v) => !(v.dayIndex === dayIndex && minuteKeyOf(v) === timeKey),
    )
    const hasAny =
      rec.temperature != null ||
      rec.temperature2 != null ||
      rec.pulse != null ||
      rec.heartRate != null ||
      rec.respiration != null ||
      rec.pain != null ||
      !!rec.status ||
      !!rec.temperatureSite
    if (hasAny) next.vitals.push(rec)
  }

  return next
}

/** 院名盖到 patient.hospitalName */
export function withHospitalBranding(
  data: ITemperatureChartData,
  hospitalName: string | null | undefined,
): ITemperatureChartData {
  const name = (hospitalName ?? '').trim()
  if (!name || data.patient.hospitalName === name) return data
  return {
    ...data,
    patient: { ...data.patient, hospitalName: name },
  }
}
