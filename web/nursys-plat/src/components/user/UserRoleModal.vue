<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { NCheckbox, NCheckboxGroup, NModal, NSpace, NTag, useMessage } from 'naive-ui'
import type { RoleLookup } from '../../api/lookup'
import { updateUserRoles } from '../../api/user'
import type { UserRow } from '../../api/user'

const props = defineProps<{
  user: UserRow | null
  roles: RoleLookup[]
  enabledRoleOptions: RoleLookup[]
  isSuper: boolean
}>()

const show = defineModel<boolean>('show', { default: false })
const emit = defineEmits<{
  saved: []
}>()

const message = useMessage()
const saving = ref(false)
const selectedRoleIds = ref<number[]>([])

/** 已选角色的权限编码（只读展示，权限跟随角色） */
const selectedPermissions = computed(() => {
  const picked = new Set(selectedRoleIds.value)
  return props.enabledRoleOptions
    .filter((r) => picked.has(r.id))
    .flatMap((r) => r.permissionCodes)
})

watch(show, (open) => {
  if (!open) return
  const row = props.user
  if (!row) {
    selectedRoleIds.value = []
    return
  }
  const byCode = new Map(props.roles.map((r) => [r.code, r.id]))
  const grantable = new Set(props.enabledRoleOptions.map((r) => r.id))
  selectedRoleIds.value = row.roles
    .map((code) => byCode.get(code))
    .filter((id): id is number => id !== undefined && grantable.has(id))
})

async function submit(): Promise<boolean> {
  const target = props.user
  if (!target) return false
  saving.value = true
  try {
    await updateUserRoles(target.id, selectedRoleIds.value)
    message.success('权限已更新')
    show.value = false
    emit('saved')
    return true
  } catch (error) {
    message.error(error instanceof Error ? error.message : '保存失败')
    return false
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <NModal
    v-model:show="show"
    preset="dialog"
    title="权限设置"
    positive-text="保存"
    negative-text="取消"
    :loading="saving"
    @positive-click="submit"
  >
    <div class="roles-target">
      账号：<b>{{ props.user?.empNo }}</b>（{{ props.user?.name }}）
    </div>
    <div v-if="!props.isSuper" class="perm-title" style="margin-bottom: 8px">
      仅可分配本人已有权限覆盖的角色
    </div>
    <NCheckboxGroup v-model:value="selectedRoleIds">
      <NSpace vertical>
        <NCheckbox
          v-for="role in props.enabledRoleOptions"
          :key="role.id"
          :value="role.id"
          :label="`${role.name}（${role.code}）`"
        />
      </NSpace>
    </NCheckboxGroup>
    <div v-if="!props.enabledRoleOptions.length" class="perm-empty">暂无可分配角色</div>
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
</template>

<style scoped>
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
</style>
