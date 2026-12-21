/**
 * 角色勾选 / 权限维护：仅前端展示分组，不改库、不改权限码。
 * 按现行 code 归类（与 nursing / nurqctl / plat 菜单对齐）。
 */

export interface PermissionUiGroup {
  key: string
  title: string
  order: number
}

const GROUPS: Array<PermissionUiGroup & { match: (code: string) => boolean }> = [
  {
    key: 'clinical',
    title: '临床业务',
    order: 10,
    match: (c) =>
      c === 'beds:view' ||
      c === 'clinical:assess' ||
      c === 'clinical:tasks' ||
      c === 'clinical:bedside' ||
      c === 'clinical:dispense' ||
      c === 'clinical:records' ||
      c === 'clinical:vitals' ||
      c === 'clinical:orders' ||
      c === 'clinical:allergy' ||
      c === 'clinical:reports' ||
      c === 'clinical:label-wrist' ||
      c === 'clinical:label-bed-card',
  },
  {
    key: 'handover',
    title: '护理交班',
    order: 20,
    match: (c) => c.startsWith('handover:'),
  },
  {
    key: 'clinical-qc',
    title: '质控台账',
    order: 30,
    match: (c) => c.startsWith('clinical:qc-'),
  },
  {
    key: 'ward-maintain',
    title: '病区维护',
    order: 40,
    match: (c) =>
      c === 'edu:manage' || c === 'med-team:manage' || c === 'clinical:user:manage',
  },
  {
    key: 'notice',
    title: '院内通知',
    order: 45,
    match: (c) => c.startsWith('notice:'),
  },
  {
    key: 'dash',
    title: '护理大屏',
    order: 50,
    match: (c) => c === 'dash:view',
  },
  {
    key: 'qc',
    title: '护理质控',
    order: 60,
    match: (c) => c.startsWith('qc:'),
  },
  {
    key: 'plat',
    title: '系统平台',
    order: 70,
    match: (c) => c.startsWith('plat:'),
  },
]

const OTHER: PermissionUiGroup = { key: 'other', title: '其他', order: 90 }

export function permissionUiGroupOf(code: string): PermissionUiGroup {
  const hit = GROUPS.find((g) => g.match(code.trim()))
  return hit ? { key: hit.key, title: hit.title, order: hit.order } : OTHER
}

/** 虚拟分组节点 key，避免与真实权限 id 冲突 */
export function permissionGroupNodeKey(groupKey: string): string {
  return `ui-group:${groupKey}`
}

export function isPermissionGroupNodeKey(key: string | number): boolean {
  return String(key).startsWith('ui-group:')
}

/** 把扁平权限按 UI 分组排序（同组内保持原相对顺序） */
export function sortByPermissionUiGroup<T>(items: T[], codeOf: (item: T) => string): T[] {
  return [...items]
    .map((item, index) => ({ item, index, g: permissionUiGroupOf(codeOf(item)) }))
    .sort((a, b) => a.g.order - b.g.order || a.index - b.index)
    .map((x) => x.item)
}

/** 按 UI 分组拆桶（同组内保持相对顺序） */
export function bucketByPermissionUiGroup<T>(
  items: T[],
  codeOf: (item: T) => string,
): Array<{ key: string; title: string; order: number; items: T[] }> {
  const bucket = new Map<string, { title: string; order: number; items: T[] }>()
  for (const item of items) {
    const g = permissionUiGroupOf(codeOf(item))
    let slot = bucket.get(g.key)
    if (!slot) {
      slot = { title: g.title, order: g.order, items: [] }
      bucket.set(g.key, slot)
    }
    slot.items.push(item)
  }
  return [...bucket.entries()]
    .sort((a, b) => a[1].order - b[1].order)
    .map(([key, slot]) => ({ key, title: slot.title, order: slot.order, items: slot.items }))
}
