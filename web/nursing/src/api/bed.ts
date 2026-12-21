import { request } from './http'
import type { BedPatient, WardTab } from '../types/bed'

export type BedWard = WardTab
export type BedPatientRow = BedPatient

export function listBedWards(): Promise<BedWard[]> {
  return request<BedWard[]>('/beds/wards')
}

export function listBedPatients(
  wardCode?: string | null,
  cureNo?: string | null,
  opts?: {
    mode?: 'in' | 'recent_out' | string | null
    outFrom?: string | null
    outTo?: string | null
  },
): Promise<BedPatientRow[]> {
  const q = new URLSearchParams()
  if (wardCode) q.set('wardCode', wardCode)
  if (cureNo) q.set('cureNo', cureNo)
  const mode = opts?.mode?.trim()
  if (mode && mode !== 'in') q.set('mode', mode)
  if (opts?.outFrom) q.set('outFrom', opts.outFrom)
  if (opts?.outTo) q.set('outTo', opts.outTo)
  const suffix = q.toString() ? `?${q}` : ''
  return request<BedPatientRow[]>(`/beds${suffix}`)
}
