import { describe, expect, it } from 'vitest'
import {
  hasVitalSlotStatus,
  parseVitalSlotStatus,
  resolveBreakOnStatus,
  vitalSlotStatusLabel,
  VitalSlotStatus,
} from '../src/slotStatus'
import { normalizeDayParts } from '../src/sheetTable'

// normalizeDayParts is not exported — test via resolve + paint path instead
import {
  createDefaultLayoutStructure,
  editableFieldsForType,
  resolveVisibleTableRows,
} from '../src'
import { DEFAULT_DATA } from '../src/constant'
import type { ITemperatureChartData } from '../src'

describe('slotStatus', () => {
  it('parses known statuses and labels', () => {
    expect(parseVitalSlotStatus('refused')).toBe(VitalSlotStatus.Refused)
    expect(vitalSlotStatusLabel(VitalSlotStatus.NotRising)).toBe('不升')
    expect(vitalSlotStatusLabel(VitalSlotStatus.Out)).toBe('外出')
    expect(hasVitalSlotStatus(VitalSlotStatus.None)).toBe(false)
    expect(hasVitalSlotStatus(VitalSlotStatus.Refused)).toBe(true)
  })

  it('breakOnStatus defaults true and can turn off', () => {
    expect(resolveBreakOnStatus(null)).toBe(true)
    expect(resolveBreakOnStatus({ breakOnStatus: true })).toBe(true)
    expect(resolveBreakOnStatus({ breakOnStatus: false })).toBe(false)
  })

  it('chart editable fields expose breakOnStatus', () => {
    expect(
      editableFieldsForType('chart').some((f) => f.key === 'breakOnStatus'),
    ).toBe(true)
  })
})

describe('bottom day subcols', () => {
  it('array bloodPressure still counts as present row', () => {
    const tree = createDefaultLayoutStructure()
    const bottom = tree.children!.find((c) => c.id === 'bottomTable')!
    const data: ITemperatureChartData = {
      ...DEFAULT_DATA,
      bottom: {
        bloodPressure: {
          0: ['120/80', '118/76'],
          1: ['122/78', '120/76', '124/80'],
        },
      },
    }
    const rows = resolveVisibleTableRows(bottom, data)
    expect(rows.some((r) => r.bind === 'bloodPressure')).toBe(true)
  })
})
