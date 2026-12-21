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

/** 时钟小时 → 固定 6 档 slot（取最近档） */
export function hourToSlot(hour: number): number {
  const h = ((Math.floor(hour) % 24) + 24) % 24
  let best = 0
  let bestDist = Infinity
  for (let i = 0; i < TIME_SLOTS.length; i++) {
    const slotH = TIME_SLOTS[i]!
    const d = Math.min(Math.abs(slotH - h), 24 - Math.abs(slotH - h))
    if (d < bestDist) {
      bestDist = d
      best = i
    }
  }
  return best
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
  slots?: Array<{
    hour: number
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
  }>
}

type WeekDtoLike = {
  header?: Record<string, unknown> | null
  days?: WeekDayDto[]
  events?: Array<{ date: string; hour: number; text: string }>
  admitDate?: string
  surgeryDate?: string
}

function headerStr(h: Record<string, unknown>, k: string): string {
  const v = h[k]
  return typeof v === 'string' ? v : ''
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

    const slots = Array.isArray(day.slots) ? day.slots : []
    const bpParts: string[] = []
    for (const h of TIME_SLOTS) {
      const slot = slots.find((s) => {
        if (s.hour !== h) return false
        return asFiniteNumber(s.sbp) != null || asFiniteNumber(s.dbp) != null
      })
      const text = formatBp(asFiniteNumber(slot?.sbp), asFiniteNumber(slot?.dbp))
      if (text) bpParts.push(text)
    }
    if (bpParts.length) {
      setBottomCell(
        bottom,
        'bloodPressure',
        dayIndex,
        bpParts.length === 1 ? bpParts[0]! : bpParts,
      )
    }

    // 每档取含体征/血压载荷的记录
    const bySlot = new Map<number, (typeof slots)[number]>()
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
      const si = hourToSlot(s.hour)
      const exact = TIME_SLOTS[si] === s.hour
      const prev = bySlot.get(si)
      if (!prev || exact) bySlot.set(si, s)
    }
    for (const [slot, s] of bySlot) {
      const status = (s.status ?? 'none').trim()
      const rec: IVitalRecord = {
        dayIndex,
        slot,
        temperature: asFiniteNumber(s.temperature),
        temperature2: asFiniteNumber(s.temperature2),
        temperatureSite: mapTempRoute(s.tempRoute),
        pulse: asFiniteNumber(s.pulse),
        heartRate: asFiniteNumber(s.heartRate),
        respiration: asFiniteNumber(s.respiration),
        pain: asFiniteNumber(s.painScore),
        status: status && status !== 'none' ? status : undefined,
      }
      vitals.push(rec)
    }
  })

  const events: ITemperatureEvent[] = []
  for (const e of raw.events ?? []) {
    const dayIndex = weekDates.indexOf(e.date)
    if (dayIndex < 0 || dayIndex >= 7) continue
    events.push({
      dayIndex,
      slot: hourToSlot(e.hour),
      label: e.text,
      time: `${String(e.hour).padStart(2, '0')}:00`,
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
    /** 当日其它时点已存血压（预览叠当前草稿时保留） */
    bpByHour?: Record<number, VitalBpDraft>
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

  const bpParts: string[] = []
  for (const h of TIME_SLOTS) {
    const draft =
      opts.hour === h
        ? { sbp: opts.slot.sbp, dbp: opts.slot.dbp }
        : opts.bpByHour?.[h]
    const text = draft ? formatBp(draft.sbp, draft.dbp) : null
    if (text) bpParts.push(text)
  }
  setBottomCell(
    next.bottom,
    'bloodPressure',
    dayIndex,
    bpParts.length === 0 ? null : bpParts.length === 1 ? bpParts[0]! : bpParts,
    clear,
  )

  if (opts.hour != null) {
    const slot = hourToSlot(opts.hour)
    const s = opts.slot
    const status = (s.slotStatus ?? 'none').trim()
    const prev = (next.vitals ?? []).find(
      (v) => v.dayIndex === dayIndex && v.slot === slot,
    )
    // 表单 null = 未填/清空预览；有值才覆盖，避免空草稿冲掉已保存点
    const pick = (draft: number | null | undefined, saved?: number) =>
      draft != null ? draft : saved
    const rec: IVitalRecord = {
      dayIndex,
      slot,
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
      (v) => !(v.dayIndex === dayIndex && v.slot === slot),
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
