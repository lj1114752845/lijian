import type { ITemperaturePatient } from '../types'
import { LabelTextNode } from '../layout/LabelTextNode'
import { LayoutDirection, MainAlign, CrossAlign } from '../layout/LayoutDirection'
import { StackNode } from '../layout/StackNode'
import { COLORS } from '../constant'

export interface PatientFieldSpec {
  id: string
  label: string
  /** 绑定 ITemperaturePatient 字段；无则用 text */
  field?: keyof ITemperaturePatient | string
  text?: string
  fontSize?: number
  color?: string
  labelColor?: string
  textColor?: string
  fontFamily?: string
  boldLabel?: boolean
  boldText?: boolean
}

const DEFAULT_PATIENT_FIELDS: PatientFieldSpec[] = [
  { id: 'patient.name', label: '姓名：', field: 'name' },
  { id: 'patient.gender', label: '性别：', field: 'gender' },
  { id: 'patient.age', label: '年龄：', field: 'age' },
  { id: 'patient.admissionDate', label: '入院日期：', field: 'admissionDate' },
  { id: 'patient.hospitalNumber', label: '病案号：', field: 'hospitalNumber' },
  { id: 'patient.department', label: '科室：', field: 'department' },
  { id: 'patient.bed', label: '床号：', field: 'bed' },
]

/**
 * 病人信息栏：水平 Stack + LabelText，主轴 SpaceBetween 均分缝隙。
 */
export function createPatientBar(
  patient: ITemperaturePatient,
  options?: {
    id?: string
    fontSize?: number
    color?: string
    fontFamily?: string
    fields?: PatientFieldSpec[]
  },
): StackNode {
  const fontSize = options?.fontSize ?? 12
  const color = options?.color ?? COLORS.text
  const fontFamily = options?.fontFamily ?? ''
  const fields =
    options && Object.prototype.hasOwnProperty.call(options, 'fields')
      ? options.fields ?? []
      : DEFAULT_PATIENT_FIELDS
  const bar = new StackNode(options?.id ?? 'patientBar', LayoutDirection.Horizontal)
    .withMainAlign(MainAlign.SpaceBetween)
    .withCrossAlign(CrossAlign.Center)

  for (const field of fields) {
    const node = new LabelTextNode(field.id)
    node.label = field.label
    const key = field.field
    if (key && key in patient) {
      node.text = String(patient[key as keyof ITemperaturePatient] || '--')
    } else {
      node.text = field.text ?? '--'
    }
    node.fontSize = field.fontSize ?? fontSize
    node.color = field.color ?? color
    node.labelColor = field.labelColor ?? ''
    node.textColor = field.textColor ?? ''
    node.fontFamily = field.fontFamily ?? fontFamily
    node.boldLabel = field.boldLabel ?? true
    node.boldText = field.boldText ?? false
    bar.addChild(node)
  }
  return bar
}
