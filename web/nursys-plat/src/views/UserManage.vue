<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { NButton, NCard, NDataTable, NInput, useMessage } from 'naive-ui'
import { listUsers, updateUserStatus } from '../api/user'
import type { UserRow } from '../api/user'
import { listRoleLookups } from '../api/lookup'
import type { RoleLookup } from '../api/lookup'
import { injectSession } from '../composables/useSession'
import UserCreateModal from '../components/user/UserCreateModal.vue'
import UserProfileModal from '../components/user/UserProfileModal.vue'
import UserRoleModal from '../components/user/UserRoleModal.vue'
import UserResetPasswordModal from '../components/user/UserResetPasswordModal.vue'
import { buildUserColumns } from '../utils/userColumns'

/** 系统平台只维护 PLAT 归属账号 */
const ACCOUNT_REALM = 'PLAT' as const

const message = useMessage()
const { session } = injectSession()
const me = computed(() => session.value?.user)
const isSuper = computed(() => Boolean(me.value?.reserved || me.value?.dataScope?.all))
const myPermissions = computed(() => new Set(me.value?.permissions ?? []))

const loading = ref(false)
const rows = ref<UserRow[]>([])
const roles = ref<RoleLookup[]>([])
const pager = reactive({ page: 1, pageSize: 20, itemCount: 0 })

const filters = reactive({
  keyword: '',
})

async function loadUsers() {
  loading.value = true
  try {
    // 平台人员不关联科室/病区，列表仅按姓名/工号筛选
    const page = await listUsers({
      accountRealm: ACCOUNT_REALM,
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

const roleNameOf = (code: string) => roles.value.find((r) => r.code === code)?.name || code

/** 只能选本人权限覆盖的角色；ADMIN 内置角色不可通过账号维护绑定 */
const enabledRoleOptions = computed(() => {
  const assignable = roles.value.filter((r) => r.code !== 'ADMIN')
  if (isSuper.value) return assignable
  const mine = myPermissions.value
  return assignable.filter((r) => r.permissionCodes.every((c) => mine.has(c)))
})

async function loadLookups() {
  roles.value = await listRoleLookups(ACCOUNT_REALM)
}

function resetFilters() {
  filters.keyword = ''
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

/* ---------- 弹窗 ---------- */

const showCreate = ref(false)
const showProfile = ref(false)
const showRoles = ref(false)
const showResetPwd = ref(false)
const profileTarget = ref<UserRow | null>(null)
const rolesTarget = ref<UserRow | null>(null)
const resetPwdTarget = ref<UserRow | null>(null)

function openProfile(row: UserRow) {
  if (row.reserved) {
    message.warning('内置超管账户信息不允许修改')
    return
  }
  profileTarget.value = row
  showProfile.value = true
}

function openResetPwd(row: UserRow) {
  if (row.reserved) {
    message.warning('内置超管账户信息不允许修改')
    return
  }
  resetPwdTarget.value = row
  showResetPwd.value = true
}

function openRoles(row: UserRow) {
  rolesTarget.value = row
  showRoles.value = true
}

/* ---------- 停用 / 启用 ---------- */

async function toggleStatus(row: UserRow) {
  const next = row.status === 1 ? 0 : 1
  try {
    await updateUserStatus(row.id, next)
    message.success(next === 1 ? '已启用' : '已停用')
    reloadUsers()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '操作失败')
  }
}

/* ---------- 表格 ---------- */

const columns = computed(() =>
  buildUserColumns({
    sessionUserId: session.value?.user.id,
    roleNameOf,
    onProfile: openProfile,
    onResetPwd: openResetPwd,
    onRoles: openRoles,
    onToggleStatus: toggleStatus,
  }),
)
</script>

<template>
  <NCard :bordered="false" class="page page-fill" title="平台账号">
    <template #header-extra>
      <NButton type="primary" @click="showCreate = true">新增账号</NButton>
    </template>

    <div class="filter-bar">
      <NInput
        v-model:value="filters.keyword"
        clearable
        placeholder="姓名 / 工号"
        style="width: 220px"
        @keyup.enter="loadUsers"
        @clear="loadUsers"
      />
      <NButton type="primary" @click="loadUsers">查询</NButton>
      <NButton @click="resetFilters">重置</NButton>
    </div>

    <div class="table-host">
      <NDataTable
        remote
        :loading="loading"
        :columns="columns"
        :data="rows"
        :row-key="(row: UserRow) => row.id"
        :pagination="pagination"
        :scroll-x="1360"
        flex-height
      />
    </div>

    <UserCreateModal
      v-model:show="showCreate"
      :account-realm="ACCOUNT_REALM"
      :enabled-role-options="enabledRoleOptions"
      @created="reloadUsers"
    />
    <UserProfileModal v-model:show="showProfile" :user="profileTarget" @saved="reloadUsers" />
    <UserRoleModal
      v-model:show="showRoles"
      :user="rolesTarget"
      :roles="roles"
      :enabled-role-options="enabledRoleOptions"
      :is-super="isSuper"
      @saved="reloadUsers"
    />
    <UserResetPasswordModal v-model:show="showResetPwd" :user="resetPwdTarget" />
  </NCard>
</template>

<style scoped>
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}
</style>
