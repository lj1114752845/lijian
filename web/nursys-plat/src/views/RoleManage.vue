<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { NButton, NCard, NDataTable, NSpace, useMessage } from 'naive-ui'
import { deleteRole, listRoles, updateRoleStatus } from '../api/user'
import type { AccountRealm, RoleVo } from '../api/user'
import { listPermissionLookups } from '../api/lookup'
import type { PermissionLookup } from '../api/lookup'
import { injectSession } from '../composables/useSession'
import RoleEditModal from '../components/role/RoleEditModal.vue'
import RolePermissionModal from '../components/role/RolePermissionModal.vue'
import { buildRoleColumns } from '../utils/roleColumns'

const message = useMessage()
const { session } = injectSession()
const me = computed(() => session.value?.user)
const isSuper = computed(() => Boolean(me.value?.reserved))
const myPermissions = computed(() => new Set(me.value?.permissions ?? []))

const domainTab = ref<AccountRealm>('CLINICAL')
const domainTabs: { key: AccountRealm; label: string }[] = [
  { key: 'CLINICAL', label: '护理' },
  { key: 'QC', label: '质控' },
  { key: 'PLAT', label: '平台' },
]

const loading = ref(false)
const rows = ref<RoleVo[]>([])
const allPerms = ref<PermissionLookup[]>([])

/** 角色权限树仅展示本人已有权限点（且同域） */
const perms = computed(() => {
  if (isSuper.value) return allPerms.value
  const mine = myPermissions.value
  return allPerms.value.filter((p) => mine.has(p.code))
})

async function load() {
  loading.value = true
  try {
    const [roleRows, permRows] = await Promise.all([
      listRoles(domainTab.value),
      listPermissionLookups(domainTab.value),
    ])
    rows.value = roleRows
    allPerms.value = permRows
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function setDomain(d: AccountRealm) {
  if (domainTab.value === d) return
  domainTab.value = d
  void load()
}

onMounted(load)

/* ---------- 新增 / 编辑 ---------- */

const showEdit = ref(false)
const editingRole = ref<RoleVo | null>(null)

/** 内置角色（后端 sys_role.reserved 判定）：不允许停用、改权限、删除 */
const isReservedRole = (row: RoleVo) => row.reserved

function openCreate() {
  editingRole.value = null
  showEdit.value = true
}

function openEdit(row: RoleVo) {
  if (row.reserved) {
    message.warning('内置角色信息不允许修改')
    return
  }
  editingRole.value = row
  showEdit.value = true
}

/* ---------- 启用 / 停用 ---------- */

async function toggleStatus(row: RoleVo) {
  const next = row.enabled === 1 ? 0 : 1
  try {
    await updateRoleStatus(row.id, next)
    message.success(next === 1 ? '已启用' : '已停用')
    await load()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '操作失败')
  }
}

/* ---------- 删除 ---------- */

async function removeRole(row: RoleVo) {
  try {
    await deleteRole(row.id)
    message.success('已删除')
    await load()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '删除失败')
  }
}

/* ---------- 权限设置 ---------- */

const showPerms = ref(false)
const permsTarget = ref<RoleVo | null>(null)

function openPerms(row: RoleVo) {
  permsTarget.value = row
  showPerms.value = true
}

/* ---------- 表格 ---------- */

const columns = computed(() =>
  buildRoleColumns({
    isReservedRole,
    onEdit: openEdit,
    onPerms: openPerms,
    onToggleStatus: toggleStatus,
    onRemove: removeRole,
  }),
)
</script>

<template>
  <NCard :bordered="false" class="page page-fill" title="角色维护">
    <template #header-extra>
      <NSpace :size="12" align="center">
        <div class="seg" role="tablist" aria-label="业务域">
          <button
            v-for="t in domainTabs"
            :key="t.key"
            type="button"
            role="tab"
            class="seg-btn"
            :class="{ active: domainTab === t.key }"
            :aria-selected="domainTab === t.key"
            @click="setDomain(t.key)"
          >
            {{ t.label }}
          </button>
        </div>
        <NButton type="primary" @click="openCreate">新增角色</NButton>
      </NSpace>
    </template>

    <div class="table-host">
      <NDataTable
        :loading="loading"
        :columns="columns"
        :data="rows"
        :row-key="(row: RoleVo) => row.id"
        :scroll-x="1200"
        flex-height
      />
    </div>

    <RoleEditModal
      v-model:show="showEdit"
      :role="editingRole"
      :domain="domainTab"
      @saved="load"
    />
    <RolePermissionModal
      v-model:show="showPerms"
      :role="permsTarget"
      :perms="perms"
      :is-super="isSuper"
      @saved="load"
    />
  </NCard>
</template>

<style scoped>
.seg {
  display: inline-flex;
  padding: 3px;
  border-radius: 8px;
  background: var(--mix-color-text-6-color-surface);
  gap: 2px;
}

.seg-btn {
  border: none;
  background: transparent;
  padding: 4px 12px;
  border-radius: 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--color-text-muted);
  cursor: pointer;
  line-height: 1.4;
}

.seg-btn.active {
  background: var(--color-surface);
  color: var(--color-primary);
  box-shadow: 0 0 0 1px rgba(var(--color-primary-rgb), 0.28);
}
</style>
