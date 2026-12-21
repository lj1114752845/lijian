/**
 * 全特性样例：对齐 https://hufe.club/canvas-editor-plugin/plugins/temperature-chart
 * 覆盖：口/腋/肛温、物理降温、不升(<35)、超量程(>42 / 脉>180)、
 * 脉搏短绌、温脉重叠、事件红字、呼吸错位、疼痛、手术日数、底栏全项。
 *
 * dayIndex 0–6；slot 0–5 → 2/6/10/14/18/22 时
 */
import type {
  ITemperatureChartData,
  IVitalRecord,
} from '@lijian/temp-chart-core'

type Vital = IVitalRecord

function v(
  dayIndex: number,
  slot: number,
  partial: Omit<Vital, 'dayIndex' | 'slot'>,
): Vital {
  return { dayIndex, slot, ...partial }
}

/** 常规一日六档：体温略波动 + 脉搏/呼吸/疼痛 */
function dayRoutine(
  dayIndex: number,
  temps: number[],
  pulses: number[],
  opts?: {
    site?: Vital['temperatureSite']
    pain?: number[]
    hr?: Array<number | undefined>
  },
): Vital[] {
  const site = opts?.site ?? 'oral'
  return [0, 1, 2, 3, 4, 5].map((slot) =>
    v(dayIndex, slot, {
      temperature: temps[slot],
      temperatureSite: site,
      pulse: pulses[slot],
      heartRate: opts?.hr?.[slot],
      respiration: 16 + ((dayIndex + slot) % 5),
      pain: opts?.pain?.[slot],
    }),
  )
}

export const FULL_FEATURE_TEMP_CHART: ITemperatureChartData = {
  patient: {
    name: '张三',
    gender: '男',
    age: '58岁',
    department: '普外科',
    bed: '12床',
    admissionDate: '2026-09-24',
    hospitalNumber: 'ZY20260924001',
  },
  /** 第 2 天手术 → 眉栏手术日数：当日 0、次日 1… */
  surgeryDate: '2026-09-25',

  vitals: [
    // —— Day0 入院日：口温 + 高热后物理降温 + 温脉近似重叠 ——
    v(0, 0, {
      temperature: 36.8,
      temperatureSite: 'oral',
      pulse: 78,
      respiration: 18,
      pain: 2,
    }),
    v(0, 1, {
      temperature: 37.2,
      temperatureSite: 'oral',
      pulse: 82,
      respiration: 18,
      pain: 3,
    }),
    // 14 时高热；同档二次测温（temperature2，降温虚线）
    v(0, 3, {
      temperature: 39.5,
      temperature2: 38.2,
      temperatureSite: 'oral',
      pulse: 110,
      respiration: 22,
      pain: 5,
    }),
    v(0, 4, {
      temperature: 38.0,
      temperatureSite: 'oral',
      pulse: 96,
      respiration: 20,
      pain: 4,
    }),
    // 温脉重叠：体温≈37.0 时脉搏刻度约落在相近纵位置（插件会外包红圈）
    v(0, 5, {
      temperature: 37.0,
      temperatureSite: 'oral',
      pulse: 72,
      respiration: 18,
      pain: 3,
    }),

    // —— Day1 手术日：腋温为主 + 术后疼痛；10 时呼吸机 R ——
    ...dayRoutine(
      1,
      [36.5, 36.8, 37.4, 37.8, 37.2, 36.9],
      [76, 80, 88, 92, 84, 78],
      {
        site: 'axilla',
        pain: [4, 5, 6, 7, 5, 4],
      },
    ).map((r) =>
      r.slot === 2 ? { ...r, respirationMark: 'R' } : r,
    ),

    // —— Day2：肛温抽样 + 脉搏短绌（心率>脉搏，斜线阴影）——
    v(2, 0, {
      temperature: 36.6,
      temperatureSite: 'rectum',
      pulse: 72,
      heartRate: 72,
      respiration: 16,
      pain: 3,
    }),
    v(2, 1, {
      temperature: 36.9,
      temperatureSite: 'rectum',
      pulse: 80,
      heartRate: 108,
      respiration: 18,
      pain: 4,
    }),
    // 外出：状态竖写 + 温脉断连（breakOnStatus 默认开）
    v(2, 2, {
      status: 'out',
    }),
    v(2, 3, {
      temperature: 37.0,
      temperatureSite: 'oral',
      pulse: 78,
      heartRate: 112,
      respiration: 17,
      pain: 2,
    }),
    v(2, 4, {
      temperature: 36.8,
      temperatureSite: 'oral',
      pulse: 76,
      heartRate: 76,
      respiration: 16,
      pain: 2,
    }),
    v(2, 5, {
      temperature: 36.7,
      temperatureSite: 'oral',
      pulse: 74,
      respiration: 16,
      pain: 1,
    }),

    // —— Day3：低体温 ↓ + 不升状态字 ——
    v(3, 0, {
      temperature: 36.2,
      temperatureSite: 'oral',
      pulse: 70,
      respiration: 15,
      pain: 1,
    }),
    v(3, 1, {
      temperature: 34.6,
      temperatureSite: 'oral',
      pulse: 68,
      respiration: 14,
      pain: 1,
    }),
    v(3, 2, {
      status: 'not_rising',
    }),
    v(3, 3, {
      temperature: 35.8,
      temperatureSite: 'oral',
      pulse: 72,
      respiration: 16,
      pain: 2,
    }),
    v(3, 4, {
      status: 'refused',
    }),
    v(3, 5, {
      temperature: 36.6,
      temperatureSite: 'oral',
      pulse: 76,
      respiration: 16,
      pain: 1,
    }),

    // —— Day4：超量程 体温>42、脉搏>180 ——
    v(4, 0, {
      temperature: 37.0,
      pulse: 80,
      respiration: 18,
      pain: 2,
    }),
    v(4, 1, {
      temperature: 42.4,
      temperatureSite: 'oral',
      pulse: 120,
      respiration: 24,
      pain: 6,
    }),
    v(4, 2, {
      temperature: 39.8,
      pulse: 188,
      respiration: 26,
      pain: 5,
    }),
    v(4, 3, {
      temperature: 38.6,
      pulse: 110,
      respiration: 22,
      pain: 4,
    }),
    v(4, 4, {
      temperature: 37.8,
      pulse: 96,
      respiration: 20,
      pain: 3,
    }),
    v(4, 5, {
      temperature: 37.2,
      pulse: 88,
      respiration: 18,
      pain: 2,
    }),

    // —— Day5：平稳恢复，口温 ——
    ...dayRoutine(
      5,
      [36.5, 36.6, 36.7, 36.8, 36.6, 36.5],
      [72, 74, 76, 78, 74, 70],
      { pain: [1, 1, 2, 1, 1, 0] },
    ),

    // —— Day6：部分缺测（只填部分档）+ 较低疼痛 ——
    v(6, 1, {
      temperature: 36.5,
      pulse: 72,
      respiration: 16,
      pain: 0,
    }),
    v(6, 3, {
      temperature: 36.6,
      pulse: 74,
      respiration: 16,
      pain: 0,
    }),
    v(6, 5, {
      temperature: 36.4,
      pulse: 70,
      respiration: 15,
      pain: 0,
    }),
  ],

  events: [
    { dayIndex: 0, slot: 1, label: '入院', time: '09:30' },
    { dayIndex: 1, slot: 2, label: '手术', time: '10:15' },
    { dayIndex: 2, slot: 0, label: '转入', time: '02:40' },
    { dayIndex: 6, slot: 3, label: '出院', time: '14:00' },
  ],

  bottom: {
    stool: {
      0: '1',
      1: '0',
      2: '1/E',
      3: '※',
      4: '1',
      5: '2',
      6: '1',
    },
    bloodPressure: {
      0: ['128/82', '118/76'],
      1: ['132/86', '118/76', '124/80'],
      2: ['120/78'],
      3: ['110/70', '108/68', '112/72', '115/74'],
      4: '136/88',
      5: ['124/80', '122/78'],
      6: '122/78',
    },
    height: { 0: '172' },
    weight: {
      0: '68',
      1: '卧床',
      2: '67.5',
      3: '67',
      4: '66.8',
      5: '67',
      6: '67.2',
    },
    intake: {
      0: '2100',
      1: '1800',
      2: '2200',
      3: '2000',
      4: '1900',
      5: '2100',
      6: '2000',
    },
    output: {
      0: '1800',
      1: '1600',
      2: '1950',
      3: '1700',
      4: '1850',
      5: '1900',
      6: '1800',
    },
    urine: {
      0: '1500',
      1: '1200',
      2: '1600',
      3: '1400',
      4: '1550',
      5: '1500',
      6: '1450',
    },
    drainage: {
      1: '120',
      2: '80',
      3: '40',
      4: '10',
    },
    allergy: {
      0: '青霉素',
      1: '青霉素',
      2: '青霉素',
      3: '青霉素',
      4: '青霉素',
      5: '青霉素',
      6: '青霉素',
    },
  },
}
