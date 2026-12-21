import { request } from './http'
import { appendPageParams, type PageResult } from './paging'

export type { PageResult } from './paging'

export interface LoginLogRow {
  id: number
  userId: number
  empNo: string
  userName: string
  loginTime: string
  clientIp: string | null
  clientChannel: string
  deviceType: string
  osName: string | null
  browserName: string | null
  deviceName: string | null
  userAgent: string | null
}

export function listLoginLogs(params: {
  empNo?: string
  userName?: string
  clientChannel?: string | null
  deviceType?: string | null
  from?: string | null
  to?: string | null
  page?: number
  pageSize?: number
}): Promise<PageResult<LoginLogRow>> {
  const q = new URLSearchParams()
  if (params.empNo?.trim()) q.set('empNo', params.empNo.trim())
  if (params.userName?.trim()) q.set('userName', params.userName.trim())
  if (params.clientChannel) q.set('clientChannel', params.clientChannel)
  if (params.deviceType) q.set('deviceType', params.deviceType)
  if (params.from) q.set('from', params.from)
  if (params.to) q.set('to', params.to)
  appendPageParams(q, params)
  const qs = q.toString()
  return request<PageResult<LoginLogRow>>(`/login-logs${qs ? `?${qs}` : ''}`)
}
