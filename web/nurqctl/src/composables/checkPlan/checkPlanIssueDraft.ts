/**
 * 检查计划整改问题草稿：编解码与空草稿（从 useCheckPlanDetail 按业务拆出）。
 * 依据 .rule/20：纯规则进本文件；页面编排仍在 composable。
 */
import type { CheckEvidenceReqItem } from '../../api/check'
import type { IssueDraft, IssueSubDraft } from './checkPlanDetailTypes'

export function emptyIssueDraft(defaultOwnerEmpNo: string | null): IssueDraft {
  return {
    id: null,
    itemId: null,
    description: '',
    severity: 'MINOR',
    ownerEmpNo: defaultOwnerEmpNo,
    dueDate: null,
    cureNo: '',
    subs: [],
    pendingName: '',
    pendingParts: [],
  }
}

/** 未选手动责任人的问题，回落到病区执行人。 */
export function applyDefaultOwners(issues: IssueDraft[], defaultOwnerEmpNo: string | null) {
  const def = defaultOwnerEmpNo
  if (!def) return
  for (const i of issues) {
    if (!i.ownerEmpNo) i.ownerEmpNo = def
  }
}

export function subsFromIssue(i: {
  evidenceForms?: Array<{ name?: string; labels?: string[]; key?: string }> | null
}): IssueSubDraft[] {
  const out: IssueSubDraft[] = []
  for (const form of i.evidenceForms || []) {
    const labels = form.labels || []
    const name = (form.name || '').trim()
    out.push({
      key: `evidence:${form.key || out.length + 1}`,
      kind: 'evidence',
      name,
      parts: labels.map((lb) => {
        if (lb.includes('说明')) return 'note'
        if (lb.includes('拍照') || lb.includes('照片')) return 'photo'
        if (lb.includes('视频')) return 'video'
        if (lb.includes('附件')) return 'file'
        return 'note'
      }),
      label: name ? `${name}（${labels.join('、') || '证据'}）` : `证据（${labels.join('、') || ''}）`,
    })
  }
  return out
}

export function encodeSubs(subs: IssueSubDraft[]): { evidenceReqs: CheckEvidenceReqItem[] } {
  const evidenceReqs = subs.map((s) => {
    const parts = new Set(s.parts || [])
    return {
      name: s.name,
      requireNote: parts.has('note'),
      requirePhoto: parts.has('photo'),
      requireVideo: parts.has('video'),
      requireFile: parts.has('file'),
    }
  })
  return { evidenceReqs }
}
