import type { SheetAssessmentSummary } from '../api/sheetAssessments'

/**
 * 评估历史关键字过滤（纯前端；列表本就按病人全量拉取）。
 * 匹配：文书名称 / 文书编码 / 创建人 / 更新人，忽略大小写与首尾空白。
 */
export function filterAssessHistory(
  rows: SheetAssessmentSummary[],
  keyword: string,
): SheetAssessmentSummary[] {
  const kw = keyword.trim().toLowerCase()
  if (!kw) return rows
  return rows.filter((r) =>
    [r.sheetName, r.sheetCode, r.createName, r.updateName].some((v) =>
      (v || '').toLowerCase().includes(kw),
    ),
  )
}
