import { request } from './http'

/** 大屏只消费「重要 + 勾选发往大屏」的通知。 */
export interface ScreenNotice {
  id: number
  title: string
  content: string | null
  level: string
  screenEnabled: boolean
  createTime: string | null
  createBy: string | null
  createName: string | null
}

/** 待确认的重要通知；`forScreen=true` 让后端只返回勾选「发往大屏」的通知。 */
export function listPendingScreenNotices(wardCode: string): Promise<ScreenNotice[]> {
  const q = new URLSearchParams()
  const ward = wardCode.trim()
  if (ward) q.set('wardCode', ward)
  q.set('forScreen', 'true')
  return request<ScreenNotice[]>(`/notices/pending-ack?${q.toString()}`)
}

/** 大屏上确认重要通知；与护士端共用同一套幂等 ack。 */
export function ackScreenNotice(id: number, wardCode: string): Promise<{ ackAt: string }> {
  const q = new URLSearchParams()
  const ward = wardCode.trim()
  if (ward) q.set('wardCode', ward)
  q.set('forScreen', 'true')
  const qs = q.toString()
  return request<{ ackAt: string }>(`/notices/${id}/ack${qs ? `?${qs}` : ''}`, {
    method: 'POST',
    body: '{}',
  })
}
