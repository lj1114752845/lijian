import type {
  ITemperatureBottomData,
  ITemperatureChartData,
  IVitalRecord,
} from './types'

export const DAY_COUNT = 7
export const TIME_SLOTS = [2, 6, 10, 14, 18, 22]

export const TEMP_MIN = 35
export const TEMP_MAX = 42
export const TEMP_MINOR_PER_MAJOR = 5

export const PULSE_MIN = 40
export const PULSE_MAX = 180

export const SLOT_MINOR_COUNT = 4

/** CE 原逻辑布局（宽固定格子；高由内容累加，不定死纸高） */
export const LAYOUT = {
  padding: 16,
  axisPulseWidth: 40,
  axisTempWidth: 38,
  minorCellWidth: 4.8,
  minorCellHeight: 19,
  headerRowHeight: 20,
  bottomRowHeight: 22,
  painRowHeight: 110,
  patientInfoHeight: 34,
  titleHeight: 36,
  sectionGap: 8,
} as const

export const GRID_WIDTH =
  DAY_COUNT * TIME_SLOTS.length * SLOT_MINOR_COUNT * LAYOUT.minorCellWidth

export const GRID_HEIGHT =
  (TEMP_MAX - TEMP_MIN) * TEMP_MINOR_PER_MAJOR * LAYOUT.minorCellHeight

export const COLORS = {
  gridMinor: '#e2e6ec',
  gridMajor: '#a8b0bb',
  gridBoundary: '#3d434d',
  slash: '#6f7680',
  night: '#f3f5f9',
  /** 体温曲线/符号（知识库：口●腋×肛○ 均蓝） */
  blue: '#1d4ed8',
  /** 脉搏● / 心率○ / 事件 / 物理降温 / 短绌阴影等红笔 */
  red: '#dc2626',
  text: '#1f2328',
  background: '#ffffff',
} as const

export const FONT_FAMILY =
  '"PingFang SC", "Microsoft YaHei", "Helvetica Neue", Arial, sans-serif'

export const SHEET_LABELS = {
  date: '日期',
  hospitalDays: '住院日数',
  surgeryDays: '手术日数',
  time: '时间',
} as const

export const BOTTOM_ROWS: {
  key: keyof ITemperatureBottomData
  label: string
}[] = [
  { key: 'stool', label: '大便(次/日)' },
  { key: 'bloodPressure', label: '血压(mmHg)' },
  { key: 'height', label: '身高(cm)' },
  { key: 'weight', label: '体重(kg)' },
  { key: 'intake', label: '总入量(ml)' },
  { key: 'output', label: '总出量(ml)' },
  { key: 'urine', label: '尿量(ml)' },
  { key: 'drainage', label: '引流量(ml)' },
  { key: 'allergy', label: '过敏药物' },
]

function sampleVitals(): IVitalRecord[] {
  const vitals: IVitalRecord[] = []
  const push = (
    dayIndex: number,
    slot: number,
    temperature: number,
    pulse: number,
    respiration: number,
    pain?: number,
  ) => {
    vitals.push({ dayIndex, slot, temperature, pulse, respiration, pain })
  }
  push(0, 2, 37.8, 92, 20, 3)
  push(0, 3, 38.0, 96, 21, 3)
  push(0, 4, 38.2, 100, 22, 4)
  push(0, 5, 37.9, 94, 20, 2)
  push(1, 0, 38.5, 104, 24, 4)
  push(1, 1, 39.0, 110, 26, 5)
  push(1, 2, 39.2, 114, 27, 5)
  // 同档复测：合并进上一条，勿另 push 同 (day,slot)
  vitals[vitals.length - 1]!.temperature2 = 37.6
  vitals[vitals.length - 1]!.temperatureSite = 'oral'
  push(1, 3, 38.1, 100, 23, 3)
  push(1, 4, 37.8, 96, 22, 2)
  push(1, 5, 37.6, 92, 21, 1)
  push(2, 0, 37.5, 90, 20, 2)
  push(2, 1, 37.3, 88, 19, 1)
  push(2, 2, 37.1, 86, 19, 0)
  push(2, 3, 36.9, 84, 18, 0)
  push(2, 4, 36.8, 82, 18, 0)
  push(2, 5, 36.7, 80, 17, 0)
  push(3, 0, 36.8, 80, 17)
  push(3, 1, 36.6, 78, 17)
  push(3, 2, 36.7, 80, 16)
  push(3, 3, 36.6, 78, 16)
  push(3, 4, 36.7, 78, 17)
  push(3, 5, 36.6, 78, 16)
  push(4, 1, 36.5, 76, 16)
  push(4, 3, 36.6, 78, 16)
  push(4, 5, 36.6, 76, 16)
  push(5, 1, 36.5, 76, 16)
  push(5, 3, 36.6, 76, 15)
  push(5, 5, 36.5, 76, 16)
  push(6, 1, 36.4, 74, 15)
  push(6, 3, 36.5, 76, 15)
  push(6, 5, 36.4, 74, 15)
  return vitals
}

export const DEFAULT_DATA: ITemperatureChartData = {
  patient: {
    name: '张三',
    gender: '男',
    age: '45',
    department: '呼吸内科',
    bed: '12',
    admissionDate: '2026-09-08',
    hospitalNumber: '20260908123',
    hospitalName: '示例医院',
  },
  surgeryDate: '',
  vitals: sampleVitals(),
  events: [{ dayIndex: 0, slot: 2, label: '入院日期', time: '09:30' }],
  bottom: {
    stool: { 0: '/', 1: '1', 2: '0', 3: '1/E', 4: '1', 5: '0', 6: '1' },
    urine: { 0: '1700', 1: '2050', 2: '1850', 3: '1800', 4: '1750', 5: '1700', 6: '1700' },
    output: { 0: '1750', 1: '2100', 2: '1900', 3: '1850', 4: '1800', 5: '1750', 6: '1750' },
    intake: { 0: '2050', 1: '2300', 2: '2150', 3: '2100', 4: '2050', 5: '2050', 6: '2050' },
    bloodPressure: {
      0: '122/78',
      1: '118/74',
      2: '120/76',
      3: '118/76',
      4: '118/74',
      5: '116/74',
      6: '118/76',
    },
    weight: { 0: '65' },
    height: { 0: '172' },
    drainage: { 0: '120', 1: '95' },
    allergy: { 0: '/' },
  },
}
