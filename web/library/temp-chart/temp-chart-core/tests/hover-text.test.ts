import { describe, expect, it } from 'vitest'
import { COLORS } from '../src/constant'
import { buildVitalHoverLines, formatVitalHoverText } from '../src/hover'

describe('formatVitalHoverText', () => {
  it('includes day, time and vital lines', () => {
    const text = formatVitalHoverText({
      dayIndex: 0,
      slot: 3,
      temperature: 39.5,
      temperatureSite: 'oral',
      pulse: 110,
      heartRate: 120,
      respiration: 22,
      pain: 4,
    })
    expect(text).toContain('第1天')
    expect(text).toContain('14:00')
    expect(text).toContain('体温  39.5℃（口温）')
    expect(text).toContain('脉搏  110次/分')
    expect(text).toContain('心率  120次/分')
    expect(text).toContain('呼吸  22次/分')
    expect(text).toContain('疼痛  4分')
  })

  it('shows retest temperature2', () => {
    const text = formatVitalHoverText({
      dayIndex: 1,
      slot: 2,
      temperature: 38.0,
      temperature2: 37.2,
    })
    expect(text).toContain('体温  38℃')
    expect(text).toContain('复测  37.2℃')
    expect(text).toContain('10:00')
  })

  it('colors match chart: temp blue, pulse/hr/pain red', () => {
    const lines = buildVitalHoverLines({
      dayIndex: 0,
      slot: 0,
      temperature: 37,
      pulse: 80,
      heartRate: 90,
      respiration: 18,
      pain: 2,
    })
    const byPrefix = (p: string) => lines.find((l) => l.text.startsWith(p))!
    expect(byPrefix('体温').color).toBe(COLORS.blue)
    expect(byPrefix('脉搏').color).toBe(COLORS.red)
    expect(byPrefix('心率').color).toBe(COLORS.red)
    expect(byPrefix('疼痛').color).toBe(COLORS.red)
  })

  it('hover colors follow chart paint overrides', () => {
    const lines = buildVitalHoverLines(
      { dayIndex: 0, slot: 0, temperature: 37, pulse: 80 },
      {
        tempColor: '#00aa00',
        pulseColor: '#aa00aa',
        heartRateColor: '#dc2626',
        coolingColor: '#dc2626',
      },
    )
    expect(lines.find((l) => l.text.startsWith('体温'))!.color).toBe('#00aa00')
    expect(lines.find((l) => l.text.startsWith('脉搏'))!.color).toBe('#aa00aa')
  })
})
