<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import {
  NButton,
  NCard,
  NCheckbox,
  NCheckboxGroup,
  NDataTable,
  NForm,
  NFormItem,
  NInput,
  NModal,
  NSelect,
  NSpace,
  NTag,
  NTreeSelect,
  useMessage,
} from 'naive-ui'
import type { FormInst, FormRules, SelectOption } from 'naive-ui'
import {
  createUser,
  updateUserProfile,
  updateUserRoles,
  updateUserStatus,
} from '../api/user'
import type { UserRow } from '../api/user'
import type { DeptLookup } from '../api/lookup'
import { injectSession } from '../composables/useSession'
import NurseLoading from '../components/NurseLoading.vue'
import { ACCOUNT_REALM, useUserList } from './user/useUserList'
import { useWardScope } from './user/useWardScope'
import { useUserColumns } from './user/useUserColumns'
import UserResetPasswordModal from './user/UserResetPasswordModal.vue'

const message = useMessage()

/* ---------- 列表 / 筛选 / 分页 ---------- */

const {
  loading,
  rows,
  roles,
  allDepts,
  filters,
  pagination,
  reloadUsers,
  onFilterScopeChange,
  onFilterRoleChange,
  resetFilters,
} = useUserList()

/* ---------- 病区范围与角色选项 ---------- */

const {
  isSuper,
  manageableWardIdSet,
  assertWardsAssignable,
  filterScopeTree,
  wardSelectOptions,
  enabledRoleOptions,
  filterRoleOptions,
  roleNameOf,
} = useWardScope(allDepts, roles)

const { session } = injectSession()

/* ---------- 新增账号 ---------- */

const showCreate = ref(false)
const createFormRef = ref<FormInst | null>(null)
const creating = ref(false)
const createForm = reactive({
  empNo: '',
  name: '',
  defaultDeptId: null as number | null,
  roleIds: [] as number[],
})

const createRules: FormRules = {
  empNo: { required: true, message: '请输入工号', trigger: ['blur', 'input'] },
  name: { required: true, message: '请输入姓名', trigger: ['blur', 'input'] },
}

function openCreate() {
  if (!isSuper.value && !manageableWardIdSet.value.size) {
    message.warning('当前账号未关联病区，无法新增人员')
    return
  }
  createForm.empNo = ''
  createForm.name = ''
  createForm.defaultDeptId = null
  createForm.roleIds = []
  showCreate.value = true
}

async function submitCreate(): Promise<boolean> {
  try {
    await createFormRef.value?.validate()
  } catch {
    return false
  }
  if (createForm.defaultDeptId == null) {
    message.warning('请选择默认病区')
    return false
  }
  const scopeErr = assertWardsAssignable([createForm.defaultDeptId])
  if (scopeErr) {
    message.warning(scopeErr)
    return false
  }
  creating.value = true
  try {
    await createUser({
      empNo: createForm.empNo.trim(),
      name: createForm.name.trim(),
      accountRealm: ACCOUNT_REALM,
      defaultDeptId: createForm.defaultDeptId,
      roleIds: createForm.roleIds,
    })
    message.success('账号已创建')
    showCreate.value = false
    reloadUsers()
    return true
  } catch (error) {
    message.error(error instanceof Error ? error.message : '创建失败')
    return false
  } finally {
    creating.value = false
  }
}

/* ---------- 维护账户信息 ---------- */

const showProfile = ref(false)
const profileFormRef = ref<FormInst | null>(null)
const savingProfile = ref(false)
const profileTarget = ref<UserRow | null>(null)
const profileForm = reactive({
  empNo: '',
  name: '',
  defaultDeptId: null as number | null,
  scopeDeptIds: [] as number[],
})

const profileRules: FormRules = {
  name: { required: true, message: '请输入姓名', trigger: ['blur', 'input'] },
}

/** 默认病区：仅已关联且可管的病区 */
const defaultDeptOptions = computed<SelectOption[]>(() => {
  const byId = new Map(allDepts.value.map((d) => [d.id, d]))
  return profileForm.scopeDeptIds
    .map((id) => byId.get(id))
    .filter((d): d is DeptLookup => !!d && d.type === 'WARD')
    .map((d) => {
      const parent = d.parentId != null ? byId.get(d.parentId) : undefined
      return {
        label: parent ? `${parent.name} / ${d.name}` : d.name,
        value: d.id,
      }
    })
})

function openProfile(row: UserRow) {
  if (row.reserved) {
    message.warning('内置超管账户信息不允许修改')
    return
  }
  profileTarget.value = row
  profileForm.empNo = row.empNo
  profileForm.name = row.name
  const scopes =
    row.scopeDeptIds?.length
      ? [...row.scopeDeptIds]
      : row.defaultDeptId != null
        ? [row.defaultDeptId]
        : []
  profileForm.scopeDeptIds = scopes.filter((id) => manageableWardIdSet.value.has(id))
  profileForm.defaultDeptId =
    row.defaultDeptId != null && profileForm.scopeDeptIds.includes(row.defaultDeptId)
      ? row.defaultDeptId
      : profileForm.scopeDeptIds[0] ?? null
  showProfile.value = true
}

function onScopeWardsChange(ids: Array<string | number> | null) {
  profileForm.scopeDeptIds = (ids ?? [])
    .map(Number)
    .filter((n) => !Number.isNaN(n) && manageableWardIdSet.value.has(n))
  if (
    profileForm.defaultDeptId != null &&
    !profileForm.scopeDeptIds.includes(profileForm.defaultDeptId)
  ) {
    profileForm.defaultDeptId = profileForm.scopeDeptIds[0] ?? null
  }
}

async function submitProfile(): Promise<boolean> {
  if (!profileTarget.value) return false
  try {
    await profileFormRef.value?.validate()
  } catch {
    return false
  }
  const scopeDeptIds = [...profileForm.scopeDeptIds]
  if (!scopeDeptIds.length) {
    message.warning('护理人员必须关联至少一个病区')
    return false
  }
  const scopeErr = assertWardsAssignable(scopeDeptIds)
  if (scopeErr) {
    message.warning(scopeErr)
    return false
  }
  savingProfile.value = true
  try {
    let defaultDeptId = profileForm.defaultDeptId
    if (defaultDeptId == null || !scopeDeptIds.includes(defaultDeptId)) {
      defaultDeptId = scopeDeptIds[0]
    }
    await updateUserProfile(profileTarget.value.id, {
      name: profileForm.name.trim(),
      defaultDeptId,
      scopeDeptIds,
    })
    message.success('账户信息已更新')
    showProfile.value = false
    reloadUsers()
    return true
  } catch (error) {
    message.error(error instanceof Error ? error.message : '保存失败')
    return false
  } finally {
    savingProfile.value = false
  }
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

/* ---------- 权限设置 ---------- */

const showRoles = ref(false)
const rolesTarget = ref<UserRow | null>(null)
const savingRoles = ref(false)
const selectedRoleIds = ref<number[]>([])

/** 已选角色的权限编码（只读展示，权限跟随角色） */
const selectedPermissions = computed(() => {
  const picked = new Set(selectedRoleIds.value)
  return enabledRoleOptions.value
    .filter((r) => picked.has(r.id))
    .flatMap((r) => r.permissionCodes)
})

function openRoles(row: UserRow) {
  rolesTarget.value = row
  const byCode = new Map(roles.value.map((r) => [r.code, r.id]))
  const grantable = new Set(enabledRoleOptions.value.map((r) => r.id))
  selectedRoleIds.value = row.roles
    .map((code) => byCode.get(code))
    .filter((id): id is number => id !== undefined && grantable.has(id))
  showRoles.value = true
}

async function submitRoles(): Promise<boolean> {
  if (!rolesTarget.value) return false
  savingRoles.value = true
  try {
    await updateUserRoles(rolesTarget.value.id, selectedRoleIds.value)
    message.success('权限已更新')
    showRoles.value = false
    reloadUsers()
    return true
  } catch (error) {
    message.error(error instanceof Error ? error.message : '保存失败')
    return false
  } finally {
    savingRoles.value = false
  }
}

/* ---------- 重置密码 ---------- */

const showResetPwd = ref(false)
const resetPwdTarget = ref<UserRow | null>(null)

function openResetPwd(row: UserRow) {
  if (row.reserved) {
    message.warning('内置超管账户信息不允许修改')
    return
  }
  resetPwdTarget.value = row
  showResetPwd.value = true
}

/* ---------- 表格 ---------- */

const columns = useUserColumns({
  currentUserId: () => session.value?.user.id,
  roleNameOf,
  openProfile,
  openResetPwd,
  openRoles,
  toggleStatus,
})
</script>

<template>
  <NCard :bordered="false" class="page page-fill" title="护理人员">
    <template #header-extra>
      <NButton type="primary" @click="openCreate">新增账号</NButton>
    </template>

    <div class="filter-bar">
      <NTreeSelect
        :value="filters.scopeId"
        :options="filterScopeTree"
        clearable
        filterable
        key-field="value"
        label-field="label"
        placeholder="科室 / 病区"
        style="width: 220px"
        @update:value="onFilterScopeChange"
      />
      <NSelect
        :value="filters.roleId"
        :options="filterRoleOptions"
        clearable
        filterable
        placeholder="角色"
        style="width: 160px"
        @update:value="onFilterRoleChange"
      />
      <NInput
        v-model:value="filters.keyword"
        clearable
        placeholder="姓名 / 工号"
        style="width: 160px"
      />
      <NButton @click="resetFilters">重置</NButton>
    </div>

    <div class="table-host">
      <NDataTable
        remote
        flex-height
        :loading="loading"
        :columns="columns"
        :data="rows"
        :row-key="(row: UserRow) => row.id"
        :pagination="pagination"
        :scroll-x="1360"
      >
        <template #loading><NurseLoading :size="88" text="加载中…" /></template>
      </NDataTable>
    </div>

    <!-- 新增账号 -->
    <NModal
      v-model:show="showCreate"
      preset="dialog"
      title="新增账号"
      positive-text="创建"
      negative-text="取消"
      :loading="creating"
      @positive-click="submitCreate"
    >
      <NForm
        ref="createFormRef"
        :model="createForm"
        :rules="createRules"
        label-placement="left"
        label-width="90"
        label-align="right"
      >
        <NFormItem label="工号" path="empNo">
          <NInput v-model:value="createForm.empNo" placeholder="登录账号，如 N1001" />
        </NFormItem>
        <NFormItem label="姓名" path="name">
          <NInput v-model:value="createForm.name" />
        </NFormItem>
        <NFormItem label="初始密码">
          <span class="profile-hint">由系统按规则生成，创建后请通知本人登录并修改</span>
        </NFormItem>
        <NFormItem label="默认病区" required>
          <NSelect
            v-model:value="createForm.defaultDeptId"
            :options="wardSelectOptions"
            filterable
            placeholder="必选病区（不可选科室）"
          />
        </NFormItem>
        <NFormItem label="角色">
          <NCheckboxGroup v-model:value="createForm.roleIds">
            <NSpace>
              <NCheckbox
                v-for="role in enabledRoleOptions"
                :key="role.id"
                :value="role.id"
                :label="role.name"
              />
            </NSpace>
          </NCheckboxGroup>
        </NFormItem>
      </NForm>
    </NModal>

    <!-- 重置密码 -->
    <UserResetPasswordModal
      v-model:show="showResetPwd"
      :target="resetPwdTarget"
      @done="reloadUsers"
    />

    <!-- 维护账户信息 -->
    <NModal
      v-model:show="showProfile"
      preset="card"
      title="维护账户信息"
      style="width: 560px"
      :mask-closable="false"
    >
      <NForm
        ref="profileFormRef"
        :model="profileForm"
        :rules="profileRules"
        label-placement="left"
        label-width="90"
        label-align="right"
      >
        <NFormItem label="工号">
          <NInput :value="profileForm.empNo" disabled />
        </NFormItem>
        <NFormItem label="姓名" path="name">
          <NInput v-model:value="profileForm.name" maxlength="100" />
        </NFormItem>
        <NFormItem label="关联病区" :show-feedback="false">
          <div class="scope-select-wrap">
            <NSelect
              :value="profileForm.scopeDeptIds"
              :options="wardSelectOptions"
              multiple
              filterable
              clearable
              max-tag-count="responsive"
              placeholder="搜索并选择病区（不可选科室）"
              @update:value="onScopeWardsChange"
            />
            <div class="profile-hint">
              只能关联病区，已选 {{ profileForm.scopeDeptIds.length }} 个。
              <template v-if="!isSuper">仅显示本人可管范围内的病区。</template>
            </div>
          </div>
        </NFormItem>
        <NFormItem label="默认病区">
          <NSelect
            v-model:value="profileForm.defaultDeptId"
            :options="defaultDeptOptions"
            clearable
            filterable
            placeholder="从已关联病区中选择默认"
            :disabled="!profileForm.scopeDeptIds.length"
          />
        </NFormItem>
      </NForm>
      <template #footer>
        <NSpace justify="end">
          <NButton @click="showProfile = false">取消</NButton>
          <NButton type="primary" :loading="savingProfile" @click="submitProfile">保存</NButton>
        </NSpace>
      </template>
    </NModal>

    <!-- 权限设置 -->
    <NModal
      v-model:show="showRoles"
      preset="dialog"
      title="权限设置"
      positive-text="保存"
      negative-text="取消"
      :loading="savingRoles"
      @positive-click="submitRoles"
    >
      <div class="roles-target">
        账号：<b>{{ rolesTarget?.empNo }}</b>（{{ rolesTarget?.name }}）
      </div>
      <div v-if="!isSuper" class="perm-title" style="margin-bottom: 8px">
        仅可分配本人已有权限覆盖的角色
      </div>
      <NCheckboxGroup v-model:value="selectedRoleIds">
        <NSpace vertical>
          <NCheckbox
            v-for="role in enabledRoleOptions"
            :key="role.id"
            :value="role.id"
            :label="`${role.name}（${role.code}）`"
          />
        </NSpace>
      </NCheckboxGroup>
      <div v-if="!enabledRoleOptions.length" class="perm-empty">暂无可分配角色</div>
      <div class="perm-block">
        <div class="perm-title">权限点（跟随角色，暂只读）：</div>
        <NSpace v-if="selectedPermissions.length" :size="6">
          <NTag v-for="code in selectedPermissions" :key="code" size="small" bordered :type="'info'">
            {{ code }}
          </NTag>
        </NSpace>
        <div v-else class="perm-empty">未选择角色</div>
      </div>
    </NModal>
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

.roles-target {
  margin-bottom: 12px;
}

.perm-block {
  margin-top: 16px;
  padding-top: 12px;
  border-top: 1px dashed var(--color-border);
}

.perm-title {
  font-size: 13px;
  color: var(--color-text-muted);
  margin-bottom: 8px;
}

.perm-empty {
  font-size: 13px;
  color: var(--color-text-muted);
}

.profile-hint {
  margin-top: 8px;
  font-size: 12px;
  line-height: 1.4;
  color: var(--color-text-muted);
}

.scope-select-wrap {
  width: 100%;
}
</style>
