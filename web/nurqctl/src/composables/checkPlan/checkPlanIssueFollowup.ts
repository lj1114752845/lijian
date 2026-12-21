import { h, ref } from 'vue'
import { NInput, type DialogApi } from 'naive-ui'
import type { UiNoticeSink } from '../../utils/uiNotice'
import {
  ISSUE_FOLLOWUP_OPTIONS,
  followupCheckIssue,
  type QcCheckEvidenceForm,
  type QcCheckIssue,
} from '../../api/check'
import { ApiError } from '../../api/http'
import { QC_WORK_STATUS } from '../../utils/qcWorkStatus'
import type { IssueDraft } from './checkPlanDetailTypes'

export function followupTypeOf(result: string | null | undefined): 'success' | 'error' | 'default' {
  const hit = ISSUE_FOLLOWUP_OPTIONS.find((o) => o.value === result)
  return hit?.type ?? 'default'
}

export function canFollowIssueOf(
  improving: boolean,
  issueId: number | null | undefined,
  serverRow: QcCheckIssue | undefined,
): boolean {
  if (!improving || issueId == null) return false
  return serverRow?.status === QC_WORK_STATUS.DONE
}

/** 整改中展示的证据行：已配置要求，或责任人已交的服务端表单。 */
export function issueEvidenceDisplayLinesOf(
  issue: IssueDraft,
  server: QcCheckIssue | undefined,
): Array<{
  key: string
  label: string
  form: QcCheckEvidenceForm | null
  viewable: boolean
}> {
  const forms = server?.evidenceForms || []
  if (forms.length) {
    return forms.map((f) => {
      const labels = (f.labels || []).join('、')
      const name = (f.name || '').trim() || '证据'
      return {
        key: f.key,
        label: labels ? `${name}（${labels}）` : name,
        form: f,
        viewable: !!(f.done || f.data?.trim()),
      }
    })
  }
  if (issue.subs.length) {
    return issue.subs.map((s) => ({
      key: s.key,
      label: s.label,
      form: null,
      viewable: false,
    }))
  }
  return []
}

export async function runFollowupOf(opts: {
  planId: number
  issueId: number
  result: string
  note?: string | null
  okMsg?: string
  message: Pick<UiNoticeSink, 'success' | 'error' | 'warning' | 'info'>
  reload: () => Promise<void>
  setSaving: (v: boolean) => void
}): Promise<void> {
  opts.setSaving(true)
  try {
    await followupCheckIssue(opts.planId, opts.issueId, opts.result, opts.note)
    opts.message.success(opts.okMsg || '已保存')
    await opts.reload()
  } catch (e) {
    opts.message.error(e instanceof ApiError ? e.message : '操作失败')
  } finally {
    opts.setSaving(false)
  }
}

export function openFollowupDialog(opts: {
  issue: IssueDraft
  result: string
  planId: number
  dialog: DialogApi
  message: Pick<UiNoticeSink, 'success' | 'error' | 'warning' | 'info'>
  reload: () => Promise<void>
  setSaving: (v: boolean) => void
}): void {
  const { issue, result } = opts
  if (issue.id == null) return
  const opt = ISSUE_FOLLOWUP_OPTIONS.find((o) => o.value === result)
  const label = opt?.label || result
  const run = (note?: string | null, okMsg?: string) =>
    runFollowupOf({
      planId: opts.planId,
      issueId: issue.id!,
      result,
      note,
      okMsg,
      message: opts.message,
      reload: opts.reload,
      setSaving: opts.setSaving,
    })

  if (result === 'EFFECTIVE') {
    opts.dialog.warning({
      title: '效果追踪',
      content: `将该整改标记为「${label}」。`,
      positiveText: '确认',
      negativeText: '取消',
      onPositiveClick: () => run(null, '已标为有效'),
    })
    return
  }
  const reason = ref('')
  opts.dialog.warning({
    title: `打回：${label}`,
    content: () =>
      h('div', [
        h(
          'p',
          { style: 'margin: 0 0 8px; line-height: 1.5' },
          '整改退回未完成，原完成记录保留。责任人会在待办里看到打回原因。',
        ),
        h(NInput, {
          value: reason.value,
          type: 'textarea',
          rows: 3,
          maxlength: 1000,
          placeholder: '请填写打回原因',
          onUpdateValue: (value: string) => {
            reason.value = value
          },
        }),
      ]),
    positiveText: '打回',
    negativeText: '取消',
    onPositiveClick: () => {
      const text = reason.value.trim()
      if (!text) {
        opts.message.warning('请填写打回原因')
        return false
      }
      return run(text, '已打回，责任人需重新完成')
    },
  })
}
