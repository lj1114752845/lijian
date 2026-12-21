export type HandShiftStatus = 'DRAFT' | 'SUBMITTED' | 'ACCEPTED' | 'CANCELLED'

export interface HandWard {
  id: string
  code: string
  name: string
}

export interface HandShiftSummary {
  id: number
  wardCode: string
  wardName: string
  shiftDate: string
  shiftType: string
  shiftTypeName?: string
  status: HandShiftStatus | string
  fromEmpNo: string
  fromName: string
  toEmpNo: string
  toName: string
  submitTime?: string | null
  acceptTime?: string | null
  summary: string
  inCount: number
  outCount: number
  criticalCount: number
  updateTime?: string | null
  updateName?: string | null
}

export interface HandModelField {
  code: string
  label: string
  required: boolean
}

export interface HandPatient {
  id: number
  /** 诊疗号；业务主关联 */
  cureNo: string
  bedNo: string
  patientName: string
  sex: string
  ageText: string
  nurseLevel: string
  dangerLevel: string
  diagnosis: string
  category: string
  modelCode?: string
  /** 模型配置的填写字段（来自 fields_json） */
  modelFields?: HandModelField[]
  sortOrder: number
  included: boolean
  focusNote: string
  situation: string
  background: string
  assessment: string
  recommendation: string
  todoText: string
  riskTags: string
  updateTime?: string | null
  updateName?: string | null
}

export interface HandShiftDetail {
  shift: HandShiftSummary
  patients: HandPatient[]
}

/** 系统关注项级别 */
export type HandFocusLevel = 'ERROR' | 'WARN' | 'INFO'

export interface HandFocusItem {
  kind: string
  kindLabel: string
  level: HandFocusLevel | string
  occurredAt?: string | null
  title: string
  detail: string
  bedNo: string
  patientName: string
  cureNo: string
  visitId?: number | null
  sourceRef?: string | null
}

export interface HandFocus {
  shiftId: number
  windowStart: string
  windowEnd: string
  /** SNAPSHOT 快照区间 / DERIVED 按当前模板推导 */
  windowSource: string
  generatedAt?: string | null
  generatedBy?: string | null
  snapshot: boolean
  readonly: boolean
  skipped: number
  items: HandFocusItem[]
}

export interface HandShiftTpl {
  id: number
  scope: 'GLOBAL' | 'WARD' | string
  wardCode: string
  code: string
  name: string
  sortOrder: number
  startTime: string
  endTime: string
  enabled: number
}

export interface ResolvedHandShiftTpl {
  source: 'GLOBAL' | 'WARD' | string
  templates: HandShiftTpl[]
  suggestedCode: string | null
  suggestedShiftDate: string | null
}

export type UpsertHandShiftTplPayload = {
  scope: 'GLOBAL' | 'WARD'
  wardCode?: string | null
  code: string
  name: string
  sortOrder: number
  startTime: string
  endTime: string
  enabled: number
}

export const shiftStatusLabel: Record<string, string> = {
  DRAFT: '拟稿',
  SUBMITTED: '已交班',
  ACCEPTED: '已接班',
  CANCELLED: '已作废',
}

/** 班次状态 → NTag type；未知状态按异常色 */
export function shiftStatusType(
  status: string,
): 'default' | 'info' | 'success' | 'warning' | 'error' {
  switch (status) {
    case 'DRAFT':
      return 'default'
    case 'SUBMITTED':
      return 'warning'
    case 'ACCEPTED':
      return 'success'
    default:
      return 'error'
  }
}

/** 护理级别展示名；code 口径见 NURSE_LEVEL 元数据 */
export function nurseLevelLabel(raw: string): string {
  const s = (raw || '').trim().toUpperCase()
  const map: Record<string, string> = {
    SPECIAL: '特级',
    I: '一级',
    II: '二级',
    III: '三级',
    IV: '四级',
  }
  return map[s] || raw || '—'
}

/** 班次码兜底展示名；优先用接口返回的 shiftTypeName / 模板 name */
export const shiftTypeLabel: Record<string, string> = {
  DAY: '白班',
  EVENING: '小夜',
  NIGHT: '大夜',
}
