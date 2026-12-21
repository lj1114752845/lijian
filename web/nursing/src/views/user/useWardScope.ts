import { computed } from 'vue'
import type { Ref } from 'vue'
import type { SelectOption, TreeSelectOption } from 'naive-ui'
import type { DeptLookup, RoleLookup } from '../../api/lookup'
import { injectSession } from '../../composables/useSession'

/**
 * 账号维护的病区范围：本人可管病区、筛选树、关联下拉、可分配角色。
 * 只做权限/选项推导，不发请求。
 */
export function useWardScope(
  allDepts: Ref<DeptLookup[]>,
  roles: Ref<RoleLookup[]>,
) {
  const { session } = injectSession()

  const me = computed(() => session.value?.user)
  const isSuper = computed(() => Boolean(me.value?.reserved || me.value?.dataScope?.all))
  const myPermissions = computed(() => new Set(me.value?.permissions ?? []))

  /** null=全院可管；空集合=无可管病区；否则仅这些病区 code */
  const myWardCodes = computed(() => {
    const ds = me.value?.dataScope
    if (!ds || ds.all) return null as Set<string> | null
    return new Set((ds.wards ?? []).map((c) => c.trim()).filter(Boolean))
  })

  /** 本人可管病区（超管/全院看全部启用病区） */
  const manageableWards = computed<DeptLookup[]>(() => {
    const wards = allDepts.value.filter((d) => d.type === 'WARD')
    const codes = myWardCodes.value
    if (codes == null) return wards
    if (codes.size === 0) return []
    return wards.filter((w) => codes.has(w.code))
  })

  const manageableWardIdSet = computed(() => new Set(manageableWards.value.map((w) => w.id)))

  function assertWardsAssignable(ids: number[]): string | null {
    if (isSuper.value) return null
    if (!manageableWardIdSet.value.size) return '当前账号未关联病区，无法维护人员'
    if (ids.some((id) => !manageableWardIdSet.value.has(id))) {
      return '只能选择本人关联病区'
    }
    return null
  }

  /** 列表筛选：仅可管病区；科室名仅作分组，不可选科室 */
  const filterScopeTree = computed<TreeSelectOption[]>(() => {
    const byId = new Map(allDepts.value.map((d) => [d.id, d]))
    const wards = manageableWards.value
    const byParent = new Map<number | null, DeptLookup[]>()
    for (const w of wards) {
      const pid = w.parentId
      const list = byParent.get(pid) ?? []
      list.push(w)
      byParent.set(pid, list)
    }
    const groups: TreeSelectOption[] = []
    for (const [pid, children] of byParent) {
      const parent = pid != null ? byId.get(pid) : undefined
      if (parent?.type === 'DEPT') {
        groups.push({
          value: parent.id,
          label: `${parent.name}（科室）`,
          disabled: true,
          children: children.map((w) => ({ value: w.id, label: w.name })),
        })
      } else {
        for (const w of children) {
          groups.push({ value: w.id, label: w.name })
        }
      }
    }
    return groups
  })

  /** 关联/新建：只出可管病区；科室仅分组标题 */
  const wardSelectOptions = computed<SelectOption[]>(() => {
    const byId = new Map(allDepts.value.map((d) => [d.id, d]))
    const wards = manageableWards.value
    const byParent = new Map<number | null, DeptLookup[]>()
    for (const w of wards) {
      const pid = w.parentId
      const list = byParent.get(pid) ?? []
      list.push(w)
      byParent.set(pid, list)
    }
    const groups: SelectOption[] = []
    for (const [pid, children] of byParent) {
      const parent = pid != null ? byId.get(pid) : undefined
      const opts = children.map((w) => ({ label: w.name, value: w.id }))
      if (parent?.type === 'DEPT') {
        groups.push({
          type: 'group',
          label: parent.name,
          key: `dept-${parent.id}`,
          children: opts,
        })
      } else {
        groups.push(...opts)
      }
    }
    return groups
  })

  const roleNameOf = (code: string) => roles.value.find((r) => r.code === code)?.name || code

  /** 只能选本人权限覆盖的角色；ADMIN 内置角色不可通过账号维护绑定 */
  const enabledRoleOptions = computed(() => {
    const assignable = roles.value.filter((r) => r.code !== 'ADMIN')
    if (isSuper.value) return assignable
    const mine = myPermissions.value
    return assignable.filter((r) => r.permissionCodes.every((c) => mine.has(c)))
  })

  /** 列表角色筛选项：本归属全部非 ADMIN 角色 */
  const filterRoleOptions = computed<SelectOption[]>(() =>
    roles.value
      .filter((r) => r.code !== 'ADMIN')
      .map((r) => ({ label: r.name, value: r.id })),
  )

  return {
    isSuper,
    myWardCodes,
    manageableWards,
    manageableWardIdSet,
    assertWardsAssignable,
    filterScopeTree,
    wardSelectOptions,
    enabledRoleOptions,
    filterRoleOptions,
    roleNameOf,
  }
}
