import type { SelectOption } from 'naive-ui'
import type { UserLookup } from '../api/lookup'

function asRoleStrings(v: unknown): string[] {
  if (!Array.isArray(v)) return []
  return v
    .map((x) => (typeof x === 'string' ? x.trim() : ''))
    .filter(Boolean)
}

export type BuildAssigneeOptionsOpts = {
  /** 已选工号：即使角色不在配置内也保留 */
  keepEmpNo?: string | null
  /**
   * 标签样式：
   * - nameRole：姓名（角色）——质控检查执行人
   * - nameRoleEmp：姓名（角色） · 工号——不良事件责任人
   */
  labelStyle?: 'nameRole' | 'nameRoleEmp'
}

/**
 * 按系统配置角色编码筛职工下拉；顺序即配置顺序。
 * 配置为空=不限制；配置有值但本病区无人命中时回落为全员，避免下拉空白。
 */
export function buildAssigneeOptions(
  users: UserLookup[],
  roleOrder: string[],
  opts: BuildAssigneeOptionsOpts = {},
): SelectOption[] {
  const order = roleOrder.map((c) => c.trim()).filter(Boolean)
  const orderUpper = order.map((c) => c.toUpperCase())
  const keep = (opts.keepEmpNo || '').trim().toUpperCase()
  const labelStyle = opts.labelStyle ?? 'nameRole'
  type Row = {
    empNo: string
    name: string
    label: string
    rank: number
  }
  const seenEmp = new Set<string>()
  const rows: Row[] = []
  for (const u of users) {
    const empNo = (u.empNo || '').trim()
    if (!empNo || seenEmp.has(empNo)) continue
    seenEmp.add(empNo)
    const codes = asRoleStrings(u.roleCodes)
    const names = asRoleStrings(u.roles)
    let rank = order.length
    const shown: string[] = []
    if (order.length > 0) {
      const hits: { idx: number; name: string }[] = []
      for (let i = 0; i < codes.length; i++) {
        const idx = orderUpper.indexOf(codes[i].toUpperCase())
        if (idx < 0) continue
        hits.push({ idx, name: names[i] || codes[i] })
      }
      if (hits.length === 0) {
        const isKeep = empNo.toUpperCase() === keep
        if (codes.length > 0 && !isKeep) continue
        rank = order.length
        for (const n of names) {
          if (!shown.includes(n)) shown.push(n)
        }
      } else {
        hits.sort((a, b) => a.idx - b.idx)
        rank = hits[0].idx
        for (const h of hits) {
          if (!shown.includes(h.name)) shown.push(h.name)
        }
      }
    } else {
      for (const n of names) {
        if (!shown.includes(n)) shown.push(n)
      }
      rank = 0
    }
    const withRoles = shown.length ? `${u.name}（${shown.join('、')}）` : u.name
    const label = labelStyle === 'nameRoleEmp' ? `${withRoles} · ${empNo}` : withRoles
    rows.push({ empNo, name: u.name, label, rank })
  }
  if (rows.length === 0 && users.length > 0 && order.length > 0) {
    return buildAssigneeOptions(users, [], opts)
  }
  rows.sort(
    (a, b) => a.rank - b.rank || a.name.localeCompare(b.name, 'zh') || a.empNo.localeCompare(b.empNo),
  )
  return rows.map((r) => ({ label: r.label, value: r.empNo, name: r.name }))
}
