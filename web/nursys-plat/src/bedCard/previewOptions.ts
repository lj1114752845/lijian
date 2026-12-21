import type { SelectOption } from 'naive-ui'

export const TARGET_DEFAULT = '__DEFAULT__'

export const genderPreviewOptions: SelectOption[] = [
  { label: '男', value: 'male' },
  { label: '女', value: 'female' },
]

export const carePreviewOptions: SelectOption[] = [
  { label: '特级', value: 'SPECIAL' },
  { label: 'Ⅰ级', value: 'I' },
  { label: 'Ⅱ级', value: 'II' },
  { label: 'Ⅲ级', value: 'III' },
]

export const careLevelLabels: { eq: string; label: string }[] = [
  { eq: 'SPECIAL', label: '特级' },
  { eq: 'I', label: 'Ⅰ级' },
  { eq: 'II', label: 'Ⅱ级' },
  { eq: 'III', label: 'Ⅲ级' },
]

export const carePreviewLabel: Record<string, string> = {
  SPECIAL: '特',
  I: 'Ⅰ',
  II: 'Ⅱ',
  III: 'Ⅲ',
}
