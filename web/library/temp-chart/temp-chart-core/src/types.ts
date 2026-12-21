/**
 * CE 体温单数据契约（对齐 @hufe921/canvas-editor-plugin-temperature-chart）。
 */
import type { VitalSlotStatus } from './slotStatus'

export type TemperatureSite = 'oral' | 'axilla' | 'rectum'

export type TemperatureChartOrientation = 'landscape' | 'portrait'

/** 底栏单日格：字符串，或多格（如血压一日 2/3/4 次 → 分格） */
export type BottomDayCell = string | string[]

/**
 * 单时点生命体征。
 * 同 (dayIndex, slot) 多条时引擎按 `dedupeVitalRecords` **先到优先**合并
 *（后到只补缺省字段，非 last-write-wins）；宿主覆盖同档请自行合并后再传入。
 */
export interface IVitalRecord {
  dayIndex: number
  slot: number
  /**
   * 真实时刻（0–24 小时，可含分钟小数）。有值时按时间轴落点，
   * `slot` 仅作为旧数据/兜底的格位索引。
   */
  timeOfDay?: number
  temperature?: number
  /**
   * 同档二次测温（℃）。有值时在同一纵格画复测点；
   * 相对首次升温红实线、降温/持平红虚线。
   */
  temperature2?: number
  temperatureSite?: TemperatureSite
  pulse?: number
  heartRate?: number
  respiration?: number
  /** 呼吸格标记（如呼吸机「R」）；有则优先于次数数字 */
  respirationMark?: string
  pain?: number
  /** 时点状态：拒测/不升/外出…；有则不画数值点 */
  status?: VitalSlotStatus | string
}

export interface ITemperatureEvent {
  dayIndex: number
  slot: number
  label: string
  time?: string
  /** 真实时刻（0–24 小时，可含分钟小数）；有值时按时间轴落点 */
  timeOfDay?: number
}

export interface ITemperatureBottomData {
  stool?: Record<number, BottomDayCell>
  urine?: Record<number, BottomDayCell>
  output?: Record<number, BottomDayCell>
  intake?: Record<number, BottomDayCell>
  bloodPressure?: Record<number, BottomDayCell>
  weight?: Record<number, BottomDayCell>
  height?: Record<number, BottomDayCell>
  drainage?: Record<number, BottomDayCell>
  allergy?: Record<number, BottomDayCell>
}

export interface ITemperaturePatient {
  name: string
  gender: string
  age: string
  department: string
  bed: string
  admissionDate: string
  hospitalNumber: string
  /** 院名；页眉 title 可绑 field=hospitalName */
  hospitalName?: string
}

export interface ITemperatureChartData {
  patient: ITemperaturePatient
  surgeryDate?: string
  /**
   * 本页 7 列对应的日历日（ISO yyyy-MM-dd）。
   * 有则日眉「日期/住院日数/手术日数」按列日历推算；无则回落 admissionDate+dayIndex（演示数据）。
   */
  weekDates?: string[]
  vitals: IVitalRecord[]
  events?: ITemperatureEvent[]
  bottom: ITemperatureBottomData
}

export interface ITemperatureChartRenderResult {
  dataURL: string
  width: number
  height: number
}
