import { describe, expect, it } from 'vitest'
import {
  allowedChildTypes,
  DEFAULT_DATA,
  dedupeVitalRecords,
  hourToSlot,
  layoutStructureBoxes,
  normalizeTemperatureSite,
  painY,
  parseDate,
  parseVitalSlotStatus,
  preferDefaultSelectionKey,
  readVitalSlotNumber,
  resolveDayCellParts,
  temperatureSiteLabel,
  TIME_SLOTS,
  LAYOUT,
  type LayoutStructureNode,
} from '../src'
import { buildVitalHoverLines } from '../src/hover'

describe('review fixes', () => {
  it('painY production helper: 0 at bottom, 10 at top', () => {
    const rowY = 100
    const rowH = LAYOUT.painRowHeight
    expect(painY(rowY, rowH, 10)).toBe(rowY)
    expect(painY(rowY, rowH, 0)).toBe(rowY + rowH)
    expect(painY(rowY, rowH, 5)).toBe(rowY + rowH / 2)
  })

  it('DEFAULT_DATA has no duplicate (day,slot)', () => {
    const keys = DEFAULT_DATA.vitals.map((r) => `${r.dayIndex}:${r.slot}`)
    expect(new Set(keys).size).toBe(keys.length)
    const retest = DEFAULT_DATA.vitals.find((r) => r.dayIndex === 1 && r.slot === 2)
    expect(retest?.temperature).toBe(39.2)
    expect(retest?.temperature2).toBe(37.6)
  })

  it('dedupeVitalRecords merges same slot', () => {
    const out = dedupeVitalRecords([
      { dayIndex: 0, slot: 1, temperature: 38, pulse: 90 },
      { dayIndex: 0, slot: 1, temperature: 37, temperature2: 36.5 },
    ])
    expect(out).toHaveLength(1)
    expect(out[0]!.temperature).toBe(38)
    expect(out[0]!.temperature2).toBe(36.5)
    expect(out[0]!.pulse).toBe(90)
  })

  it('normalizes nursing site aliases', () => {
    expect(normalizeTemperatureSite('axillary')).toBe('axilla')
    expect(normalizeTemperatureSite('rectal')).toBe('rectum')
    expect(normalizeTemperatureSite('unknown')).toBe('oral')
    expect(temperatureSiteLabel('axillary')).toBe('腋温')
    expect(temperatureSiteLabel('rectal')).toBe('肛温')
  })

  it('parseDate rejects overflow dates', () => {
    expect(parseDate('2026-13-45')).toBeNull()
    expect(parseDate('2026-02-30')).toBeNull()
    expect(parseDate('2026-09-08')?.getDate()).toBe(8)
  })

  it('hourToSlot finds nearest TIME_SLOTS', () => {
    expect(hourToSlot(2)).toBe(0)
    expect(hourToSlot(7)).toBe(1)
    expect(hourToSlot(22)).toBe(TIME_SLOTS.length - 1)
    expect(hourToSlot(23)).toBe(TIME_SLOTS.length - 1) // nearer 22
    expect(hourToSlot(0)).toBe(0) // nearer 2
  })

  it('weekDates short list does not fall back to admission+day', () => {
    const data = {
      ...DEFAULT_DATA,
      weekDates: ['2026-09-08', '2026-09-09', '2026-09-10'],
    }
    const cells = resolveDayCellParts(data, 'date', 'admissionDate')
    expect(cells[0]).toEqual(['09-08'])
    expect(cells[2]).toEqual(['09-10'])
    expect(cells[3]).toBeNull()
    expect(cells[6]).toBeNull()
  })

  it('hstack only allows labelText children', () => {
    expect(allowedChildTypes('hstack')).toEqual(['labelText'])
  })

  it('hover respects tempField bind', () => {
    const lines = buildVitalHoverLines(
      { dayIndex: 0, slot: 0, temperature: 37, pulse: 80 },
      undefined,
      { chart: { bind: 'vitals', tempField: 'pulse', pulseField: 'pulse', heartRateField: 'heartRate' } },
    )
    // tempField=pulse → 体温行读 pulse 数值
    expect(lines.some((l) => l.text.startsWith('体温  80'))).toBe(true)
  })

  it('readVitalSlotNumber only accepts finite numbers', () => {
    expect(
      readVitalSlotNumber({ dayIndex: 0, slot: 0, temperature: 38.5 }, 'temperature'),
    ).toBe(38.5)
    expect(
      readVitalSlotNumber(
        { dayIndex: 0, slot: 0, temperature: '38.5' as unknown as number },
        'temperature',
      ),
    ).toBeUndefined()
  })

  it('parseVitalSlotStatus accepts Chinese labels', () => {
    expect(parseVitalSlotStatus('拒测')).toBe('refused')
    expect(parseVitalSlotStatus('外出')).toBe('out')
  })

  it('bloodPressure empty slots are preserved; all-empty array → slash', () => {
    const data = {
      ...DEFAULT_DATA,
      bottom: {
        ...DEFAULT_DATA.bottom,
        bloodPressure: {
          0: ['120/80', '', '118/76'],
          1: ['', ''],
        },
      },
    }
    const cells = resolveDayCellParts(data, 'value', 'bloodPressure')
    expect(cells[0]).toEqual(['120/80', '', '118/76'])
    expect(cells[1]).toBeNull()
  })

  it('DEFAULT_DATA has hospitalName for title bind', () => {
    expect(DEFAULT_DATA.patient.hospitalName).toBeTruthy()
  })

  it('preferDefaultSelectionKey picks first title without magic id', () => {
    const root: LayoutStructureNode = {
      id: 'rootX',
      name: '页',
      type: 'page',
      children: [
        {
          id: 'wrap',
          name: 'wrap',
          type: 'vstack',
          children: [
            { id: 't1', name: '标题', type: 'title', props: { text: '院' } },
          ],
        },
      ],
    }
    expect(preferDefaultSelectionKey(root)).toBe('t1')
  })

  it('unknown type with margin is not double-counted in layoutStructureBoxes', () => {
    const child: LayoutStructureNode = {
      id: 'title1',
      name: 't',
      type: 'title',
      props: { text: 'A', fontSize: 16 },
    }
    const weird: LayoutStructureNode = {
      id: 'weird',
      name: 'unknown',
      type: 'customBlock' as LayoutStructureNode['type'],
      props: { marginTop: 10, marginBottom: 10 },
      children: [child],
    }
    const root: LayoutStructureNode = {
      id: 'page',
      name: 'p',
      type: 'page',
      props: { paddingY: 0, paddingX: 16 },
      children: [weird],
    }
    const boxes = layoutStructureBoxes(root)
    const w = boxes.get('weird')!
    // 单次外边距：top+content+bottom，不是 2×
    expect(w.height).toBe(10 + (boxes.get('title1')?.height ?? 0) + 10)
  })
})
