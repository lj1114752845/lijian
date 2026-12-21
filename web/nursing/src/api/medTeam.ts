import { request } from './http'

export interface MedTeam {
  id: number
  code: string
  name: string
  wardCode: string
  wardName?: string | null
  enabled: number
  remark?: string | null
  memberCount: number
  createTime?: string | null
  createName?: string | null
  updateTime?: string | null
  updateName?: string | null
}

export interface MedTeamMember {
  id: number
  userId: number
  empNo: string
  name: string
}

export function listMedTeams(wardCode?: string | null): Promise<MedTeam[]> {
  const q = new URLSearchParams()
  if (wardCode) q.set('wardCode', wardCode)
  const qs = q.toString()
  return request<MedTeam[]>(`/med-teams${qs ? `?${qs}` : ''}`)
}

export function createMedTeam(body: {
  code: string
  name: string
  wardCode: string
  remark?: string | null
  enabled?: number
}): Promise<number> {
  return request<number>('/med-teams', { method: 'POST', body: JSON.stringify(body) })
}

export function updateMedTeam(
  id: number,
  body: { name: string; remark?: string | null },
): Promise<void> {
  return request<void>(`/med-teams/${id}`, { method: 'PUT', body: JSON.stringify(body) })
}

export function updateMedTeamStatus(id: number, enabled: number): Promise<void> {
  return request<void>(`/med-teams/${id}/status`, {
    method: 'PATCH',
    body: JSON.stringify({ enabled }),
  })
}

export function deleteMedTeam(id: number): Promise<void> {
  return request<void>(`/med-teams/${id}`, { method: 'DELETE' })
}

export function listMedTeamMembers(id: number): Promise<MedTeamMember[]> {
  return request<MedTeamMember[]>(`/med-teams/${id}/members`)
}

export function replaceMedTeamMembers(id: number, userIds: number[]): Promise<void> {
  return request<void>(`/med-teams/${id}/members`, {
    method: 'PUT',
    body: JSON.stringify({ userIds }),
  })
}
