/**
 * 任务列表主行标题：优先 title（各任务/步骤唯一），空才回退 content。
 * 勿用 content 优先——手术准备等批量任务的 content 是同一份准备说明，
 * 会把 FASTING/SKIN/ASSESS/RETURN 四条显示成同名「重复措施」。
 * content 作补充说明放 meta 行（与移动端 task_tile 口径一致）。
 */
export function nurseTaskDisplayTitle(row: {
  title?: string | null
  content?: string | null
}): string {
  return (row.title ?? '').trim() || (row.content ?? '').trim() || '—'
}

/** meta 行补充说明：content 与标题相同或为空时不重复展示；打回原因不在此展示。 */
export function nurseTaskContentNote(row: {
  title?: string | null
  content?: string | null
}): string | null {
  const content = (row.content ?? '').trim()
  if (!content) return null
  if (content.startsWith('打回：') || content.startsWith('打回:')) return null
  if (content === (row.title ?? '').trim()) return null
  return content
}

/**
 * 手术派生任务（规则开 PRE_OP_CARE 护理包）meta 行展示「手术：名称」，
 * 让护士看出这批术前措施对应哪台手术。手术名由规则上下文注入 payload.surgeryName
 * （首任务 + 滚动继承）；非手术任务无此键返回 null。与移动端 task_tile 口径一致。
 */
export function nurseTaskSurgeryNote(row: {
  payload?: Record<string, unknown> | null
}): string | null {
  const name = (row.payload?.surgeryName ?? '').toString().trim()
  return name ? `手术：${name}` : null
}
