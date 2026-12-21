import { describe, expect, it } from 'vitest'
import { createPatientBar } from '../src/components/PatientBar'
import { Box } from '../src/layout/Box'
import { LayoutConstraints } from '../src/layout/LayoutConstraints'
import { LabelTextNode } from '../src/layout/LabelTextNode'
import { LayoutDirection, MainAlign } from '../src/layout/LayoutDirection'
import { StackNode } from '../src/layout/StackNode'
import { TitleBlock } from '../src/layout/TitleBlock'
import type { ITemperaturePatient } from '../src/types'

const patient: ITemperaturePatient = {
  name: '张三',
  gender: '男',
  age: '58岁',
  department: '普外科',
  bed: '12床',
  admissionDate: '2026-09-24',
  hospitalNumber: 'ZY001',
}

describe('layout Stack + LabelText', () => {
  it('horizontal SpaceBetween places first and last at ends', () => {
    const stack = new StackNode('row', LayoutDirection.Horizontal).withMainAlign(
      MainAlign.SpaceBetween,
    )
    const a = new LabelTextNode('a')
    a.label = 'A：'
    a.text = '1'
    a.fontSize = 12
    const b = new LabelTextNode('b')
    b.label = 'B：'
    b.text = '2'
    b.fontSize = 12
    stack.addChildren([a, b])
    stack.withSize(200, 20)
    stack.measure(new LayoutConstraints(200, 20))
    stack.place(new Box(0, 0, 200, 20))
    expect(a.layoutBox!.x).toBe(0)
    expect(b.layoutBox!.x + b.layoutBox!.width).toBeCloseTo(200, 0)
  })

  it('horizontal Start + gap places second child after first + gap', () => {
    const stack = new StackNode('row', LayoutDirection.Horizontal)
      .withMainAlign(MainAlign.Start)
      .withGap(30)
    const a = new LabelTextNode('a')
    a.label = 'A：'
    a.text = '1'
    a.fontSize = 12
    const b = new LabelTextNode('b')
    b.label = 'B：'
    b.text = '2'
    b.fontSize = 12
    stack.addChildren([a, b])
    stack.withSize(400, 20)
    stack.measure(new LayoutConstraints(400, 20))
    stack.place(new Box(0, 0, 400, 20))
    expect(a.layoutBox!.x).toBe(0)
    expect(b.layoutBox!.x).toBe(a.layoutBox!.width + 30)
  })
})

describe('TitleBlock + PatientBar', () => {
  it('TitleBlock inserts spaces for CJK title', () => {
    const t = new TitleBlock()
    t.title = '体温单'
    expect(t.displayTitle).toBe('体 温 单')
  })

  it('PatientBar builds 7 label texts', () => {
    const bar = createPatientBar(patient)
    expect(bar.children).toHaveLength(7)
    expect((bar.children[0] as LabelTextNode).label).toBe('姓名：')
    expect((bar.children[0] as LabelTextNode).text).toBe('张三')
  })
})
