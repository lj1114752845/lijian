import { request } from './http'

export type NoticeLevel = 'NORMAL' | 'IMPORTANT'
export type NoticeScope = 'WARD' | 'LIST' | 'ALL'

export interface NoticeWard {
  code: string
  name: string
}

export interface NoticeSendScope {
  all: boolean
  wards: NoticeWard[]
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

export interface NoticeRecipientsPreview {
  recipients: number
  bulk: boolean
}

export interface NoticeBroadcastResult {
  id: number
  recipients: number
}

export interface SentNotice {
  id: number
  title: string
  content: string | null
  level: string
  scope: string
  wardCode: string | null
  screenEnabled: boolean
  createTime: string | null
  withdrawn: boolean
}

export interface NoticeReceiptUser {
  empNo: string
  name: string
  at: string | null
}

export interface NoticeStats {
  id: number
  level: string
  scope: string
  total: number | null
  read: number
  acked: number
  ackedUsers: NoticeReceiptUser[]
  pendingUsers: NoticeReceiptUser[]
  pendingCount: number
  receiptTruncated: boolean
}

/** 我可发送的范围：all=可全院；wards=可选病区。 */
export function getSendScope(): Promise<NoticeSendScope> {
  return request<NoticeSendScope>('/notices/send-scope')
}

export function previewRecipients(req: NoticeBroadcastReq): Promise<NoticeRecipientsPreview> {
  return request<NoticeRecipientsPreview>('/notices/recipients/preview', {
    method: 'POST',
    body: JSON.stringify(req),
  })
}

export function broadcast(req: NoticeBroadcastReq): Promise<NoticeBroadcastResult> {
  return request<NoticeBroadcastResult>('/notices/broadcast', {
    method: 'POST',
    body: JSON.stringify(req),
  })
}

export function listSent(): Promise<SentNotice[]> {
  return request<SentNotice[]>('/notices/sent')
}

export function withdraw(id: number): Promise<null> {
  return request<null>(`/notices/${id}/withdraw`, { method: 'POST', body: '{}' })
}

export function stats(id: number): Promise<NoticeStats> {
  return request<NoticeStats>(`/notices/${id}/stats`)
}
