import { request } from './http'

export type NoticeLevel = 'NORMAL' | 'IMPORTANT'
export type NoticeScope = 'WARD' | 'LIST' | 'ALL'

export interface AppNotice {
  id: number
  title: string
  content: string | null
  bizType: string
  bizRefId: string
  wardCode: string | null
  planNo: string | null
  scope: NoticeScope | string
  level: NoticeLevel | string
  /** 是否发往大屏；护士 PC / App 不受影响 */
  screenEnabled: boolean
  read: boolean
  /** 重要消息确认时间；普通消息恒为 null */
  ackAt: string | null
  createTime: string | null
  createBy: string | null
  createName: string | null
  /** 已发送列表用 */
  withdrawn: boolean
}

export interface AppNoticeMine {
  unreadCount: number
  /** 未确认的重要消息数（客户端显示「待确认 N」） */
  pendingAckCount: number
  items: AppNotice[]
  /** 是否还有更早的一页（滚到底用最后一条 id 作 beforeId 续拉） */
  hasMore: boolean
}

export interface NoticePage {
  /** 页大小；服务端默认/上限 50 */
  limit?: number
  /** 游标：上一页最后一条 id；首页不传 */
  beforeId?: number | null
}

export interface NoticeBroadcastReq {
  title: string
  content?: string | null
  level: NoticeLevel
  scope: NoticeScope
  wardCode?: string | null
  empNos?: string[]
  /** 是否发往大屏；默认 false */
  screenEnabled?: boolean
}

export interface NoticeBroadcastResult {
  id: number
  recipients: number
}

export interface NoticeRecipientsPreview {
  recipients: number
  bulk: boolean
}

/** 「指定人员」候选：本病区在职护士。 */
export interface NoticeRecipient {
  empNo: string
  name: string
}

export function listNoticeCandidates(wardCode: string): Promise<NoticeRecipient[]> {
  return request<NoticeRecipient[]>(
    `/notices/recipients/candidates?wardCode=${encodeURIComponent(wardCode)}`,
  )
}

export interface NoticeReceiptUser {
  empNo: string
  name: string
  /** 已确认列表为确认时间；未确认列表为 null */
  at: string | null
}

export interface NoticeStats {
  id: number
  level: string
  scope: string
  total: number | null
  read: number
  acked: number
  /** 已确认人员（重要消息） */
  ackedUsers: NoticeReceiptUser[]
  /** 未确认人员（重要消息） */
  pendingUsers: NoticeReceiptUser[]
  /** 未确认实际人数（不受展示上限影响） */
  pendingCount: number
  /** 名单是否因超过上限被截断 */
  receiptTruncated: boolean
}

function withWard(path: string, wardCode?: string): string {
  const w = (wardCode ?? '').trim()
  return w ? `${path}?wardCode=${encodeURIComponent(w)}` : path
}

/** 收件箱（游标分页）。传 wardCode 才会收到「病区」类通知；滚到底用最后一条 id 作 beforeId 续拉。 */
export function listMyNotices(wardCode?: string, page: NoticePage = {}): Promise<AppNoticeMine> {
  const q = new URLSearchParams()
  const w = (wardCode ?? '').trim()
  if (w) q.set('wardCode', w)
  if (page.limit) q.set('limit', String(page.limit))
  if (page.beforeId) q.set('beforeId', String(page.beforeId))
  const qs = q.toString()
  return request<AppNoticeMine>(qs ? `/notices/mine?${qs}` : '/notices/mine')
}

/** 待确认的重要消息（强制弹窗队列）。 */
export function listPendingAck(wardCode?: string): Promise<AppNotice[]> {
  return request<AppNotice[]>(withWard('/notices/pending-ack', wardCode))
}

export function markNoticeRead(id: number, wardCode?: string): Promise<null> {
  return request<null>(withWard(`/notices/${id}/read`, wardCode), { method: 'POST', body: '{}' })
}

/** 重要消息确认（弹窗唯一出口），幂等。 */
export function ackNotice(id: number, wardCode?: string): Promise<{ ackAt: string }> {
  return request<{ ackAt: string }>(withWard(`/notices/${id}/ack`, wardCode), {
    method: 'POST',
    body: '{}',
  })
}

export function markAllNoticesRead(wardCode?: string): Promise<null> {
  return request<null>(withWard('/notices/read-all', wardCode), { method: 'POST', body: '{}' })
}

/** 发送前预览人数（只算不发）。 */
export function previewNoticeRecipients(req: NoticeBroadcastReq): Promise<NoticeRecipientsPreview> {
  return request<NoticeRecipientsPreview>('/notices/recipients/preview', {
    method: 'POST',
    body: JSON.stringify(req),
  })
}

export function broadcastNotice(req: NoticeBroadcastReq): Promise<NoticeBroadcastResult> {
  return request<NoticeBroadcastResult>('/notices/broadcast', {
    method: 'POST',
    body: JSON.stringify(req),
  })
}

export function withdrawNotice(id: number): Promise<null> {
  return request<null>(`/notices/${id}/withdraw`, { method: 'POST', body: '{}' })
}

export function listSentNotices(): Promise<AppNotice[]> {
  return request<AppNotice[]>('/notices/sent')
}

export function noticeStats(id: number): Promise<NoticeStats> {
  return request<NoticeStats>(`/notices/${id}/stats`)
}
