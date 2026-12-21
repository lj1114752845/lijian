import { formatPatientLabel } from '../utils/format'
import { getRealtimeConnectionId, REALTIME_CONNECTION_HEADER } from './realtimeConnectionId'

/** SSE 实时事件（与后端 RealtimeEventTypes 对齐） */
export type RealtimeEventType =
  | 'TASK_CHANGED'
  | 'PATIENT_CHANGED'
  | 'ASSESS_CHANGED'
  | 'VITAL_CHANGED'
  | 'ADVERSE_CHANGED'
  | 'CHECK_CHANGED'
  | 'RISK_CHANGED'
  | 'KPI_CHANGED'
  | 'HANDOVER_CHANGED'
  | 'NOTICE_CHANGED'
  | 'HEARTBEAT'

export interface RealtimeEvent {
  v: number
  type: RealtimeEventType
  at?: string
  wardCode?: string
  cureNo?: string
  op?: string
  taskId?: string
  status?: number
  /** 床号 / 姓名：后端按 cureNo 回填，供提示文案 */
  bedNo?: string
  patientName?: string
  /** 不良事件：事件 id / 单号 / 上报人工号（退回通知按本人过滤） */
  eventId?: number
  eventNo?: string
  reporterEmpNo?: string
  /** 质控检查：计划 / 问题 / 整改责任人 */
  planId?: number
  planNo?: string
  issueId?: number
  ownerEmpNo?: string
  /** 高危个案：个案 / 措施 */
  caseId?: number
  caseNo?: string
  measureId?: number
  /** 质量指标：周期 / 超标数 */
  periodId?: number
  periodType?: string
  periodKey?: string
  alertCount?: number
  /** 院内通知 NOTICE_CHANGED */
  noticeId?: number
  title?: string
  scope?: string
  level?: string
  /** 是否发往大屏；DASH 客户端据此过滤 */
  screenEnabled?: boolean
  bizType?: string
  empNos?: string[]
  /** 交班 */
  shiftId?: number
}

export type RealtimeListener = (event: RealtimeEvent) => void

const listeners = new Set<RealtimeListener>()

export function onRealtimeEvent(listener: RealtimeListener): () => void {
  listeners.add(listener)
  return () => {
    listeners.delete(listener)
  }
}

/** 「301-2床 张三」；缺字段则降级。 */
export function realtimePatientLabel(e: RealtimeEvent): string {
  return formatPatientLabel(e.bedNo, e.patientName, e.cureNo)
}

function withPatient(e: RealtimeEvent, text: string): string {
  const who = realtimePatientLabel(e)
  return who ? `${who} · ${text}` : text
}

/** 轻提示文案；HEARTBEAT / ROLL 返回 null。 */
export function realtimeNoticeText(e: RealtimeEvent): string | null {
  switch (e.type) {
    case 'TASK_CHANGED': {
      switch ((e.op ?? '').toUpperCase()) {
        case 'CREATE':
          return withPatient(e, '有新护理任务')
        case 'COMPLETE':
          return withPatient(e, '任务已完成')
        case 'CANCEL':
          return withPatient(e, '任务已取消')
        case 'ROLL':
          // 定时滚动：列表静默刷新即可，不弹「任务状态已更新」以免空跑刷屏
          return null
        default:
          return withPatient(e, '任务有更新')
      }
    }
    case 'PATIENT_CHANGED': {
      const op = (e.op ?? '').toUpperCase()
      if (op.includes('RISK')) return withPatient(e, '风险标识有更新')
      if (op === 'ADMIT') return withPatient(e, '新入院')
      if (op === 'DISCHARGE') return withPatient(e, '已出院')
      if (op === 'TRANSFER') return withPatient(e, '转床/转科')
      if (op === 'NURSE_LEVEL') return withPatient(e, '护理级别已更新')
      if (op === 'DIET') return withPatient(e, '饮食已更新')
      if (op.includes('ORDER')) return withPatient(e, '医嘱有更新')
      if (op === 'ALLERGY') return withPatient(e, '过敏信息有更新')
      if (op === 'LAB' || op === 'EXAM') return withPatient(e, '检验检查有更新')
      return withPatient(e, '病人信息有更新')
    }
    case 'ASSESS_CHANGED':
      return withPatient(e, '评估记录有更新')
    case 'VITAL_CHANGED':
    case 'HANDOVER_CHANGED':
      // 协作页静默重拉，不弹轻提示
      return null
    case 'ADVERSE_CHANGED': {
      const no = (e.eventNo ?? '').trim()
      const suffix = no ? `（${no}）` : ''
      switch ((e.op ?? '').toUpperCase()) {
        case 'RETURNED':
          return `不良事件已退回${suffix}。如需重新申报，请再填写一份发生报告并归档`
        case 'RESUBMITTED':
          return `不良事件已重新提交${suffix}`
        case 'CLOSED':
          return `不良事件已结案${suffix}`
        default:
          return `不良事件有更新${suffix}`
      }
    }
    case 'CHECK_CHANGED': {
      const no = (e.planNo ?? '').trim()
      const suffix = no ? `（${no}）` : ''
      // 仅计划/问题状态类 op 弹提示；其它静默（详情页仍可重拉）
      switch ((e.op ?? '').toUpperCase()) {
        case 'ASSIGN':
          return `有检查整改待办${suffix}，请到「检查整改」处理`
        case 'ISSUE_DONE':
          return `检查问题已完成整改${suffix}`
        case 'ISSUE_RETURN':
          return `检查问题已打回${suffix}`
        case 'CLOSED':
          return `质控检查已完成${suffix}`
        case 'START':
          return null
        default:
          return null
      }
    }
    case 'RISK_CHANGED': {
      const no = (e.caseNo ?? '').trim()
      const suffix = no ? `（${no}）` : ''
      switch ((e.op ?? '').toUpperCase()) {
        case 'ASSIGN':
        case 'ENROLL':
          return `有高危防护待办${suffix}，请到「高危防护」处理`
        case 'MEASURE_DONE':
          return `高危防护措施已完成${suffix}`
        case 'CLEARED':
          return `高危个案已转归${suffix}`
        default:
          return `高危风险有更新${suffix}`
      }
    }
    case 'KPI_CHANGED': {
      const key = (e.periodKey ?? '').trim()
      const suffix = key ? `（${key}）` : ''
      switch ((e.op ?? '').toUpperCase()) {
        case 'CONFIRM_ALERT':
          return `质量指标确认有超标${suffix}，请到「指标关注」查看`
        case 'CONFIRM':
          return `质量指标已确认发布${suffix}`
        case 'REOPEN':
          return `质量指标周期已重开${suffix}`
        default:
          return `质量指标有更新${suffix}`
      }
    }
    case 'NOTICE_CHANGED': {
      const t = (e.title ?? '').trim()
      return t || '有新的院内通知'
    }
    default:
      return null
  }
}

/** 院内通知是否针对当前用户（ALL 或 empNos 含本人）。 */
export function realtimeNoticeForMe(e: RealtimeEvent, myEmpNo: string | null | undefined): boolean {
  if (e.type !== 'NOTICE_CHANGED') return false
  const me = (myEmpNo ?? '').trim()
  if (!me) return false
  const scope = (e.scope ?? '').trim().toUpperCase()
  if (scope === 'ALL' || !scope) return true
  const list = (e.empNos ?? []).map((x) => String(x).trim()).filter(Boolean)
  if (list.length === 0) return false
  const meU = me.toUpperCase()
  return list.some((x) => x.toUpperCase() === meU)
}

function emit(event: RealtimeEvent) {
  if (event.type === 'HEARTBEAT') return
  for (const fn of listeners) {
    try {
      fn(event)
    } catch {
      // 单订阅者异常不影响其它
    }
  }
}

function parseSseChunk(buffer: string): { events: RealtimeEvent[]; rest: string } {
  const parts = buffer.split('\n\n')
  const rest = parts.pop() ?? ''
  const events: RealtimeEvent[] = []
  for (const block of parts) {
    let dataLine = ''
    for (const line of block.split('\n')) {
      if (line.startsWith('data:')) {
        dataLine += line.slice(5).trim()
      }
    }
    if (!dataLine) continue
    try {
      const parsed = JSON.parse(dataLine) as RealtimeEvent
      if (parsed?.type) events.push(parsed)
    } catch {
      // ignore malformed
    }
  }
  return { events, rest }
}

/**
 * 用 fetch + Cookie / Bearer 订阅病区 SSE。
 * 支持单病区 `wardCode` 或多病区 `wardCodes`（一路连接，避免占满浏览器同域连接数）。
 * 返回 stop 函数。
 */
export function connectRealtimeStream(options: {
  wardCode?: string
  wardCodes?: string[]
  /** nurqctl 用 Bearer；缺省仍走 Cookie（同源） */
  accessToken?: string | null
  signal?: AbortSignal
}): () => void {
  const wards: string[] = []
  const seen = new Set<string>()
  const push = (raw: string | undefined) => {
    const w = (raw ?? '').trim()
    if (!w) return
    const key = w.toUpperCase()
    if (seen.has(key)) return
    seen.add(key)
    wards.push(w)
  }
  for (const w of options.wardCodes ?? []) push(w)
  push(options.wardCode)
  if (!wards.length) return () => {}

  const query =
    wards.length === 1
      ? `wardCode=${encodeURIComponent(wards[0]!)}`
      : `wardCodes=${encodeURIComponent(wards.join(','))}`

  const ac = new AbortController()
  const onAbort = () => ac.abort()
  options.signal?.addEventListener('abort', onAbort)

  let stopped = false
  let retryTimer: ReturnType<typeof setTimeout> | null = null
  let buffer = ''

  const stop = () => {
    stopped = true
    if (retryTimer != null) clearTimeout(retryTimer)
    options.signal?.removeEventListener('abort', onAbort)
    ac.abort()
  }

  const loop = async () => {
    while (!stopped) {
      try {
        const token = (options.accessToken ?? '').trim()
        const headers: Record<string, string> = {
          Accept: 'text/event-stream',
          'X-Client-Channel': 'QC',
          [REALTIME_CONNECTION_HEADER]: getRealtimeConnectionId(),
        }
        if (token) headers.Authorization = `Bearer ${token}`
        const res = await fetch(`/api/events/stream?${query}`, {
          method: 'GET',
          credentials: 'include',
          headers,
          signal: ac.signal,
        })
        if (!res.ok || !res.body) {
          throw new Error(`SSE ${res.status}`)
        }
        const reader = res.body.getReader()
        const decoder = new TextDecoder('utf-8')
        buffer = ''
        while (!stopped) {
          const { done, value } = await reader.read()
          if (done) break
          buffer += decoder.decode(value, { stream: true })
          const parsed = parseSseChunk(buffer)
          buffer = parsed.rest
          for (const ev of parsed.events) emit(ev)
        }
      } catch (e) {
        if (stopped || (e instanceof DOMException && e.name === 'AbortError')) return
      }
      if (stopped) return
      await new Promise<void>((resolve) => {
        retryTimer = setTimeout(resolve, 3000)
      })
    }
  }

  void loop()
  return stop
}

const MAX_WARDS_PER_STREAM = 32

/** 质控多病区：合并为单条 SSE（上限 [MAX_WARDS_PER_STREAM]），双开标签页也不占满连接池。 */
export function connectRealtimeStreams(options: {
  wardCodes: string[]
  accessToken?: string | null
  signal?: AbortSignal
}): () => void {
  const seen = new Set<string>()
  const wards: string[] = []
  for (const raw of options.wardCodes) {
    const w = raw.trim()
    if (!w) continue
    const key = w.toUpperCase()
    if (seen.has(key)) continue
    seen.add(key)
    wards.push(w)
    if (wards.length >= MAX_WARDS_PER_STREAM) break
  }
  return connectRealtimeStream({
    wardCodes: wards,
    accessToken: options.accessToken,
    signal: options.signal,
  })
}
