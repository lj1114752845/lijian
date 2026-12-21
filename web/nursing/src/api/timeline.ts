import { request } from './http'

/** 时间轴一项：行=病人、列=小时；planTime 为空表示未排期（前端落第一列）。 */
export interface TimelineItem {
  id: string
  cureNo: string
  bedNo?: string | null
  patientName?: string | null
  /** 护理任务类型 / 床旁作业种类码 */
  category: string
  title: string
  status: number
  planTime?: string | null
  assigneeName?: string | null
  overdue?: boolean
}

/** 时间轴响应：列由前端按 items 实际占用的小时生成，startTime 仅用于高亮当前小时。 */
export interface TimelineResponse {
  startTime: string
  items: TimelineItem[]
}

/** 护理任务时间轴：列=有任务的整点小时，不限制未来时间；`cureNos` 为空即整个病区（只读，不做未来推演）。 */
export function getNurseTaskTimeline(params: {
  wardCode: string
  cureNos?: string[]
  myPatients?: boolean
}): Promise<TimelineResponse> {
  const q = new URLSearchParams()
  q.set('wardCode', params.wardCode)
  for (const cureNo of params.cureNos ?? []) q.append('cureNos', cureNo)
  if (params.myPatients) q.set('myPatients', 'true')
  return request<TimelineResponse>(`/nurse-tasks/timeline?${q}`)
}

/** 床旁作业时间轴：列=有作业的整点小时，不限制未来时间；`cureNos` 为空即整个病区；kinds 逗号分隔，不传即全部。 */
export function getBedsideTimeline(params: {
  wardCode: string
  cureNos?: string[]
  myPatients?: boolean
  kinds?: string
}): Promise<TimelineResponse> {
  const q = new URLSearchParams()
  q.set('wardCode', params.wardCode)
  for (const cureNo of params.cureNos ?? []) q.append('cureNos', cureNo)
  if (params.myPatients) q.set('myPatients', 'true')
  if (params.kinds) q.set('kinds', params.kinds)
  return request<TimelineResponse>(`/bedside/works/timeline?${q}`)
}
