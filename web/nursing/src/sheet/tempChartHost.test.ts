/**
 * 护理宿主适配：周 API → ITemperatureChartData（vitest）。
 */
import { describe, expect, it } from 'vitest'
import {
  hourToSlot,
  mapTempRoute,
  mergeDraftIntoChartData,
  weekApiToChartData,
} from './tempChartHost'

describe('tempChartHost', () => {
  it('maps tempRoute codes', () => {
    expect(mapTempRoute('oral')).toBe('oral')
    expect(mapTempRoute('axillary')).toBe('axilla')
    expect(mapTempRoute('rectal')).toBe('rectum')
    expect(mapTempRoute('')).toBeUndefined()
  })

  it('maps hour to 4-hour cell index', () => {
    expect(hourToSlot(0)).toBe(0)
    expect(hourToSlot(2)).toBe(0)
    expect(hourToSlot(3)).toBe(0)
    expect(hourToSlot(4)).toBe(1)
    expect(hourToSlot(6)).toBe(1)
    expect(hourToSlot(7)).toBe(1)
    expect(hourToSlot(14)).toBe(3)
    expect(hourToSlot(22)).toBe(5)
    expect(hourToSlot(23)).toBe(5)
  })

  it('keeps same-cell multiple readings and uses recordedAt for time axis', () => {
    const data = weekApiToChartData({
      header: { patientName: '复测' },
      days: [
        {
          date: '2026-10-01',
          bpReadings: [],
          slots: [
            { hour: 6, recordedAt: '2026-10-01T05:10:00', temperature: 36.5 },
            { hour: 6, recordedAt: '2026-10-01T05:40:00', temperature: 37.0 },
          ],
        },
      ],
    })
    expect(data.vitals).toHaveLength(2)
    expect(data.vitals.map((v) => v.slot)).toEqual([1, 1])
    expect(data.vitals[0]?.timeOfDay).toBeCloseTo(5 + 10 / 60, 5)
    expect(data.vitals[1]?.timeOfDay).toBeCloseTo(5 + 40 / 60, 5)
  })

  it('weekApiToChartData builds vitals + bottom + route', () => {
    const data = weekApiToChartData({
      header: {
        hospitalName: '示范医院',
        patientName: '张三',
        ageText: '45岁',
        gender: '男',
        wardName: '内科一病区',
        bedNo: '12',
        inpatientNo: 'ZY001',
      },
      surgeryDate: '2026-09-30',
      days: [
        {
          date: '2026-10-01',
          hospitalDay: 3,
          stool: '1',
          bpReadings: [
            { sbp: 120, dbp: 80 },
            { sbp: 118, dbp: 76 },
          ],
          slots: [
            {
              hour: 6,
              temperature: 36.8,
              tempRoute: 'axillary',
              pulse: 78,
              status: 'none',
            },
          ],
        },
      ],
      events: [{ date: '2026-10-01', hour: 10, text: '入院' }],
    })

    expect(data.patient.name).toBe('张三')
    expect(data.patient.hospitalName).toBe('示范医院')
    expect(data.patient.admissionDate).toBe('2026-09-29')
    expect(data.surgeryDate).toBe('2026-09-30')
    expect(data.weekDates).toEqual(['2026-10-01'])
    expect(data.vitals.some((v) => v.temperatureSite === 'axilla' && v.temperature === 36.8)).toBe(
      true,
    )
    expect(data.bottom.stool?.[0]).toBe('1')
    expect(data.bottom.bloodPressure?.[0]).toEqual(['120/80', '118/76'])
    expect(data.events?.[0]?.label).toBe('入院')
    // 底栏键存在（即使无值也有空对象），便于「有字段显示」
    expect(Object.prototype.hasOwnProperty.call(data.bottom, 'allergy')).toBe(true)
  })

  it('weekApiToChartData does not derive bottom bp from slots when bpReadings is empty', () => {
    const data = weekApiToChartData({
      days: [
        {
          date: '2026-10-01',
          bpReadings: [],
          slots: [
            { hour: 6, sbp: 120, dbp: 80 },
            { hour: 18, sbp: 118, dbp: 76 },
          ],
        },
      ],
    })

    expect(data.bottom.bloodPressure?.[0]).toBeUndefined()
  })

  it('weekApiToChartData coerces numeric strings', () => {
    const data = weekApiToChartData({
      header: { patientName: '演示' },
      days: [
        {
          date: '2026-09-26',
          bpReadings: [],
          slots: [
            {
              hour: 6,
              temperature: '36.2',
              pulse: '70',
              respiration: '18',
              tempRoute: 'axillary',
            },
          ],
        },
      ],
    })
    const v = data.vitals.find((x) => x.dayIndex === 0 && x.slot === 1)
    expect(v?.temperature).toBe(36.2)
    expect(v?.pulse).toBe(70)
    expect(v?.respiration).toBe(18)
  })

  it('mergeDraft overlays slot bp without wiping saved vitals on empty fields', () => {
    const base = weekApiToChartData({
      header: { patientName: '李四' },
      days: [
        {
          date: '2026-10-01',
          stool: '2',
          bpReadings: [
            { sbp: 110, dbp: 70 },
            { sbp: 118, dbp: 76 },
          ],
          slots: [
            { hour: 6, temperature: 36.5, tempRoute: 'oral', pulse: 72 },
          ],
        },
      ],
    })
    const merged = mergeDraftIntoChartData(base, {
      weekDates: ['2026-10-01'],
      date: '2026-10-01',
      hour: 6,
      slot: {
        temperature: 37.2,
        tempRoute: 'axillary',
        slotStatus: 'none',
        pulse: 80,
        sbp: 125,
        dbp: 82,
      },
      day: { values: { stool: '' } },
      dayItems: [{ code: 'stool', chartKey: 'stool' }],
      bpByBucket: {
        0: { sbp: 110, dbp: 70 },
        1: { sbp: 118, dbp: 76 },
      },
    })
    const v = merged.vitals.find((x) => x.dayIndex === 0 && x.slot === 1)
    expect(v?.temperature).toBe(37.2)
    expect(v?.temperatureSite).toBe('axilla')
    expect(merged.bottom.stool?.[0]).toBeUndefined()
    expect(merged.bottom.bloodPressure?.[0]).toEqual(['125/82', '118/76'])

    const kept = mergeDraftIntoChartData(base, {
      weekDates: ['2026-10-01'],
      date: '2026-10-01',
      hour: 6,
      slot: { slotStatus: 'none' },
      day: { values: { stool: '2' } },
      dayItems: [{ code: 'stool', chartKey: 'stool' }],
      bpByBucket: {
        0: { sbp: 110, dbp: 70 },
        1: { sbp: 118, dbp: 76 },
      },
    })
    const keptV = kept.vitals.find((x) => x.dayIndex === 0 && x.slot === 1)
    expect(keptV?.temperature).toBe(36.5)
    expect(keptV?.pulse).toBe(72)
    expect(kept.bottom.stool?.[0]).toBe('2')
    // 空草稿不得清掉同段已存血压（06:00 属于 [00,12)）
    expect(kept.bottom.bloodPressure?.[0]).toEqual(['110/70', '118/76'])
  })

  it('mergeDraft keeps saved bp when editing a slot without bp', () => {
    const base = weekApiToChartData({
      header: { patientName: '王五' },
      days: [
        {
          date: '2026-10-01',
          bpReadings: [{ sbp: 120, dbp: 80 }, {}],
          slots: [
            { hour: 6, recordedAt: '2026-10-01T06:00:00', temperature: 36.5 },
          ],
        },
      ],
    })
    const merged = mergeDraftIntoChartData(base, {
      weekDates: ['2026-10-01'],
      date: '2026-10-01',
      hour: 2,
      slot: { temperature: 36.8 },
      day: {},
      bpByBucket: { 0: { sbp: 120, dbp: 80 } },
    })
    expect(merged.bottom.bloodPressure?.[0]).toEqual(['120/80', ''])
  })

  it('mergeDraft does not touch bp when hour is null', () => {
    const base = weekApiToChartData({
      header: { patientName: '赵六' },
      days: [
        {
          date: '2026-10-01',
          bpReadings: [{ sbp: 120, dbp: 80 }, {}],
          slots: [{ hour: 6, recordedAt: '2026-10-01T06:00:00' }],
        },
      ],
    })
    const merged = mergeDraftIntoChartData(base, {
      weekDates: ['2026-10-01'],
      date: '2026-10-01',
      hour: null,
      slot: {},
      day: { values: { intake: '2000' } },
      dayItems: [{ code: 'intake', chartKey: 'intake' }],
    })
    expect(merged.bottom.bloodPressure?.[0]).toEqual(['120/80', ''])
    expect(merged.bottom.intake?.[0]).toBe('2000')
  })
})
