/** 检查计划详情：打分 / 问题草稿类型（从 useCheckPlanDetail 拆出）。 */

export type ScoreDraft = {
  itemId: number
  result: string | null
  remark: string
  evidenceDataByKey: Record<string, Record<string, unknown>>
}

export type IssueSubDraft = {
  key: string
  kind: 'evidence'
  name: string
  label: string
  parts?: string[]
}

export type IssueDraft = {
  id: number | null
  itemId: number | null
  description: string
  severity: string
  ownerEmpNo: string | null
  dueDate: string | null
  cureNo: string
  subs: IssueSubDraft[]
  pendingName: string
  pendingParts: string[]
}

export const TEMP_PART_OPTIONS = [
  { label: '说明', value: 'note' },
  { label: '拍照', value: 'photo' },
  { label: '视频', value: 'video' },
  { label: '附件', value: 'file' },
]
