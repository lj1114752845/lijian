import { request } from './http'
import type {
  HandFocus,
  HandPatient,
  HandShiftDetail,
  HandShiftSummary,
  HandShiftTpl,
  HandWard,
  ResolvedHandShiftTpl,
  UpsertHandShiftTplPayload,
} from '../types/handover'

export function listHandWards(): Promise<HandWard[]> {
  return request<HandWard[]>('/handover/wards')
}

export function resolveHandShiftTemplates(wardCode: string): Promise<ResolvedHandShiftTpl> {
  const q = new URLSearchParams({ wardCode })
  return request<ResolvedHandShiftTpl>(`/handover/shift-templates/resolved?${q}`)
}

export function listHandShiftTemplates(
  scope: 'GLOBAL' | 'WARD',
  wardCode?: string,
): Promise<HandShiftTpl[]> {
  const q = new URLSearchParams({ scope })
  if (wardCode) q.set('wardCode', wardCode)
  return request<HandShiftTpl[]>(`/handover/shift-templates?${q}`)
}

export function createHandShiftTpl(body: UpsertHandShiftTplPayload): Promise<HandShiftTpl> {
  return request<HandShiftTpl>('/handover/shift-templates', {
    method: 'POST',
    body: JSON.stringify(body),
  })
}

export function updateHandShiftTpl(
  id: number,
  body: UpsertHandShiftTplPayload,
): Promise<HandShiftTpl> {
  return request<HandShiftTpl>(`/handover/shift-templates/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  })
}

export function deleteHandShiftTpl(id: number): Promise<void> {
  return request<void>(`/handover/shift-templates/${id}`, { method: 'DELETE' })
}

export function clearWardHandShiftTemplates(wardCode: string): Promise<void> {
  const q = new URLSearchParams({ wardCode })
  return request<void>(`/handover/shift-templates/ward?${q}`, { method: 'DELETE' })
}

export function listHandShifts(wardCode: string, date: string): Promise<HandShiftSummary[]> {
  const q = new URLSearchParams({ wardCode, date })
  return request<HandShiftSummary[]>(`/handover/shifts?${q}`)
}

export function getHandShift(id: number): Promise<HandShiftDetail> {
  return request<HandShiftDetail>(`/handover/shifts/${id}`)
}

/** 系统关注项：拟稿实时算，已交班/已接班读快照 */
export function getHandFocus(id: number): Promise<HandFocus> {
  return request<HandFocus>(`/handover/shifts/${id}/focus`)
}

/** 重新汇总并写快照；仅拟稿状态可用 */
export function refreshHandFocus(id: number): Promise<HandFocus> {
  return request<HandFocus>(`/handover/shifts/${id}/focus/refresh`, { method: 'POST' })
}

export function createHandShift(body: {
  wardCode: string
  shiftDate: string
  shiftType?: string
}): Promise<HandShiftDetail> {
  return request<HandShiftDetail>('/handover/shifts', {
    method: 'POST',
    body: JSON.stringify(body),
  })
}

export interface HandSaveResult {
  savedAt: string
  updateName: string
  /** true=首次保存，false=再次修改 */
  created: boolean
}

export interface HandSaveAllResult {
  savedAt: string
  updateName: string
  /** true=综述首次保存（同时会写系统关注项快照） */
  created: boolean
  patientCount: number
}

export type SaveHandPatientPayload = {
  id: number
} & Partial<
  Pick<
    HandPatient,
    | 'included'
    | 'focusNote'
    | 'situation'
    | 'background'
    | 'assessment'
    | 'recommendation'
    | 'todoText'
  >
>

/** 保存本班：综述 + 改动过的病人行，一次事务提交 */
export function saveHandShift(
  id: number,
  body: { summary: string; patients: SaveHandPatientPayload[] },
): Promise<HandSaveAllResult> {
  return request<HandSaveAllResult>(`/handover/shifts/${id}/save`, {
    method: 'POST',
    body: JSON.stringify(body),
  })
}

export function updateHandShiftSummary(id: number, summary: string): Promise<HandSaveResult> {
  return request<HandSaveResult>(`/handover/shifts/${id}`, {
    method: 'PUT',
    body: JSON.stringify({ summary }),
  })
}

export function updateHandPatient(
  shiftId: number,
  patientId: number,
  body: Partial<
    Pick<
      HandPatient,
      | 'included'
      | 'focusNote'
      | 'situation'
      | 'background'
      | 'assessment'
      | 'recommendation'
      | 'todoText'
    >
  >,
): Promise<HandSaveResult> {
  return request<HandSaveResult>(`/handover/shifts/${shiftId}/patients/${patientId}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  })
}

export function submitHandShift(id: number): Promise<HandShiftDetail> {
  return request<HandShiftDetail>(`/handover/shifts/${id}/submit`, { method: 'POST' })
}

export function acceptHandShift(id: number): Promise<HandShiftDetail> {
  return request<HandShiftDetail>(`/handover/shifts/${id}/accept`, { method: 'POST' })
}

export function cancelHandShift(id: number): Promise<void> {
  return request<void>(`/handover/shifts/${id}/cancel`, { method: 'POST' })
}
