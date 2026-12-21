import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useMessage } from 'naive-ui'
import { listUsers } from '../../api/user'
import type { UserRow } from '../../api/user'
import { listDeptLookups, listRoleLookups } from '../../api/lookup'
import type { DeptLookup, RoleLookup } from '../../api/lookup'

/** 护理端只维护 CLINICAL 归属账号 */
export const ACCOUNT_REALM = 'CLINICAL' as const

/**
 * 护理人员列表：查询条件、分页、姓名防抖、角色/科室下拉。
 * 页面专属逻辑，放在 views/user 下，不提升为全局 composable。
 */
export function useUserList() {
  const message = useMessage()

  const loading = ref(false)
  const rows = ref<UserRow[]>([])
  const roles = ref<RoleLookup[]>([])
  const allDepts = ref<DeptLookup[]>([])
  const pager = reactive({ page: 1, pageSize: 20, itemCount: 0 })

  const filters = reactive({
    scopeId: null as number | null,
    roleId: null as number | null,
    keyword: '',
  })

  async function loadUsers() {
    loading.value = true
    try {
      let deptId: number | null = null
      let wardId: number | null = null
      if (filters.scopeId != null) {
        const hit = allDepts.value.find((d) => d.id === filters.scopeId)
        // 筛选树科室节点已 disabled，正常只会选到病区
        if (hit?.type === 'WARD') wardId = hit.id
        else if (hit?.type === 'DEPT') deptId = hit.id
      }
      const page = await listUsers({
        accountRealm: ACCOUNT_REALM,
        deptId,
        wardId,
        roleId: filters.roleId,
        name: filters.keyword,
        page: pager.page,
        pageSize: pager.pageSize,
      })
      rows.value = page.list
      pager.itemCount = page.total
    } catch (error) {
      message.error(error instanceof Error ? error.message : '加载失败')
      rows.value = []
      pager.itemCount = 0
    } finally {
      loading.value = false
    }
  }

  function reloadUsers() {
    void loadUsers()
  }

  const pagination = computed(() => ({
    page: pager.page,
    pageSize: pager.pageSize,
    itemCount: pager.itemCount,
    showSizePicker: true,
    pageSizes: [10, 20, 50, 100],
    prefix: ({ itemCount }: { itemCount: number | undefined }) => `共 ${itemCount ?? 0} 条`,
    onUpdatePage: (page: number) => {
      pager.page = page
      void loadUsers()
    },
    onUpdatePageSize: (pageSize: number) => {
      pager.pageSize = pageSize
      pager.page = 1
      void loadUsers()
    },
  }))

  async function loadLookups() {
    const [roleRows, deptRows] = await Promise.all([
      listRoleLookups(ACCOUNT_REALM),
      listDeptLookups(),
    ])
    roles.value = roleRows
    allDepts.value = deptRows
  }

  function onFilterScopeChange(value: number | null) {
    filters.scopeId = value
    pager.page = 1
    void loadUsers()
  }

  function onFilterRoleChange(value: number | null) {
    filters.roleId = value
    pager.page = 1
    void loadUsers()
  }

  let keywordTimer: ReturnType<typeof setTimeout> | null = null

  function clearKeywordTimer() {
    if (keywordTimer != null) {
      clearTimeout(keywordTimer)
      keywordTimer = null
    }
  }

  /** 姓名/工号输入防抖查询，避免连打触发请求 */
  watch(
    () => filters.keyword,
    () => {
      clearKeywordTimer()
      keywordTimer = setTimeout(() => {
        keywordTimer = null
        pager.page = 1
        void loadUsers()
      }, 300)
    },
  )

  function resetFilters() {
    filters.scopeId = null
    filters.roleId = null
    filters.keyword = ''
    clearKeywordTimer() // 取消 keyword watch 刚排上的防抖，避免重置后再打一次
    pager.page = 1
    void loadUsers()
  }

  async function load() {
    try {
      await loadLookups()
      await loadUsers()
    } catch (error) {
      message.error(error instanceof Error ? error.message : '加载失败')
    }
  }

  onMounted(load)
  onBeforeUnmount(clearKeywordTimer)

  return {
    loading,
    rows,
    roles,
    allDepts,
    pager,
    filters,
    pagination,
    loadUsers,
    reloadUsers,
    loadLookups,
    onFilterScopeChange,
    onFilterRoleChange,
    resetFilters,
    clearKeywordTimer,
  }
}
