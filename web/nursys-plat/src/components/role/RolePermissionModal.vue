<script setup lang="ts">
import { computed, h, ref, watch } from 'vue'
import { NInput, NModal, NScrollbar, NTree, useMessage } from 'naive-ui'
import type { TreeOption } from 'naive-ui'
import { updateRolePermissions } from '../../api/user'
import type { RoleVo } from '../../api/user'
import type { PermissionLookup } from '../../api/lookup'
import { isPermissionGroupNodeKey, permissionUiGroupOf } from '../../data/permissionUiGroups'

const props = defineProps<{
  role: RoleVo | null
  perms: PermissionLookup[]
  isSuper: boolean
}>()

const show = defineModel<boolean>('show', { default: false })
const emit = defineEmits<{
  saved: []
}>()

const message = useMessage()
const saving = ref(false)
const selectedPermissionIds = ref<number[]>([])
/** 已停用但仍绑在角色上的权限：勾选树不展示，保存时原样保留 */
const preservedDisabledPermissionIds = ref<number[]>([])
const permKeyword = ref('')

/** 菜单挂按钮；顶级按 UI 分组用 title 分区展示，不参与勾选 */
const permGroups = computed(() => {
  const menus = props.perms.filter((p) => p.type === 1)
  const buttons = props.perms.filter((p) => p.type === 2)
  const labelOf = (p: PermissionLookup) => `${p.name}（${p.code}）`
  const chip = (text: string, cls: string) => () => h('span', { class: ['perm-chip', cls] }, text)
  const selected = new Set(selectedPermissionIds.value)
  const buttonNode = (b: PermissionLookup): TreeOption => ({
    key: b.id,
    label: labelOf(b),
    class: 'perm-node-btn',
    checkboxDisabled: b.parentId != null && !selected.has(b.parentId),
    prefix: () => h('span', { class: 'perm-rail', 'aria-hidden': 'true' }),
    suffix: chip('按钮', 'chip-btn'),
  })
  const menuNodes: TreeOption[] = menus.map((m) => {
    const kids = buttons.filter((b) => b.parentId === m.id).map(buttonNode)
    return {
      key: m.id,
      label: labelOf(m),
      class: 'perm-node-menu',
      suffix: chip('菜单', 'chip-menu'),
      children: kids.length ? kids : undefined,
    }
  })
  const boundMenuIds = new Set(menus.map((m) => m.id))
  const orphanButtons = buttons
    .filter((b) => b.parentId == null || !boundMenuIds.has(b.parentId))
    .map(buttonNode)

  const bucket = new Map<string, { title: string; order: number; kids: TreeOption[] }>()
  const pushGroup = (code: string, node: TreeOption) => {
    const g = permissionUiGroupOf(code)
    let slot = bucket.get(g.key)
    if (!slot) {
      slot = { title: g.title, order: g.order, kids: [] }
      bucket.set(g.key, slot)
    }
    slot.kids.push(node)
  }
  for (const m of menus) {
    const node = menuNodes.find((n) => n.key === m.id)
    if (node) pushGroup(m.code, node)
  }
  for (const b of buttons.filter((x) => x.parentId == null || !boundMenuIds.has(x.parentId))) {
    const node = orphanButtons.find((n) => n.key === b.id)
    if (node) pushGroup(b.code, node)
  }

  const groups = [...bucket.entries()]
    .sort((a, b) => a[1].order - b[1].order)
    .map(([key, slot]) => ({ key, title: slot.title, children: slot.kids }))

  const kw = permKeyword.value.trim().toLowerCase()
  if (!kw) return groups
  const match = (opt: TreeOption) => String(opt.label ?? '').toLowerCase().includes(kw)
  const filterTree = (list: TreeOption[]): TreeOption[] => {
    const out: TreeOption[] = []
    for (const n of list) {
      const children = n.children ? filterTree(n.children) : undefined
      if (match(n) || (children && children.length)) out.push({ ...n, children })
    }
    return out
  }
  return groups
    .map((g) => ({ ...g, children: filterTree(g.children) }))
    .filter((g) => g.children.length > 0)
})

function permNodeProps({ option }: { option: TreeOption }) {
  return { class: typeof option.class === 'string' ? option.class : undefined }
}

function descendantIds(parentId: number): number[] {
  const kids = props.perms.filter((p) => p.parentId === parentId)
  return kids.flatMap((k) => [k.id, ...descendantIds(k.id)])
}

function onCheckedKeysUpdate(
  keys: Array<string | number>,
  _options: Array<TreeOption | null>,
  meta: { node: TreeOption | null; action: 'check' | 'uncheck' },
) {
  const next = keys
    .filter((k) => !isPermissionGroupNodeKey(k))
    .map(Number)
    .filter((n) => Number.isFinite(n))
  const prev = selectedPermissionIds.value
  if (meta.node?.key != null && isPermissionGroupNodeKey(meta.node.key)) {
    return
  }
  const id = meta.node?.key != null ? Number(meta.node.key) : null
  if (id == null || !Number.isFinite(id)) {
    selectedPermissionIds.value = next
    return
  }
  const row = props.perms.find((p) => p.id === id)
  if (!row) {
    selectedPermissionIds.value = next
    return
  }

  if (meta.action === 'check') {
    if (row.parentId != null && !prev.includes(row.parentId)) {
      message.warning('请先勾选上级权限')
      return
    }
    selectedPermissionIds.value = next
    return
  }

  const drop = new Set([id, ...descendantIds(id)])
  selectedPermissionIds.value = prev.filter((x) => !drop.has(x))
}

watch(show, (open) => {
  if (!open) return
  const row = props.role
  permKeyword.value = ''
  const enabledIds = new Set(props.perms.map((p) => p.id))
  selectedPermissionIds.value = row ? row.permissionIds.filter((id) => enabledIds.has(id)) : []
  preservedDisabledPermissionIds.value = row
    ? row.permissionIds.filter((id) => !enabledIds.has(id))
    : []
})

async function submit(): Promise<boolean> {
  const target = props.role
  if (!target) return false
  saving.value = true
  try {
    const ids = [...new Set([...selectedPermissionIds.value, ...preservedDisabledPermissionIds.value])]
    await updateRolePermissions(target.id, ids)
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
      角色：<b>{{ props.role?.name }}</b>（{{ props.role?.code }}）
    </div>
    <div v-if="!props.isSuper" class="roles-target" style="font-size: 12px; color: var(--color-text-muted)">
      仅可勾选本人已有的权限；本人没有的权限会保留在角色上且不可改
    </div>
    <div
      v-if="preservedDisabledPermissionIds.length"
      class="roles-target"
      style="font-size: 12px; color: var(--color-text-muted)"
    >
      另有 {{ preservedDisabledPermissionIds.length }} 项已停用权限仍绑定本角色（不展示、保存时保留）
    </div>
    <NInput
      v-model:value="permKeyword"
      clearable
      placeholder="搜索权限名称/编码"
      class="perm-filter"
    />
    <NScrollbar class="perm-groups" style="max-height: 420px">
      <section v-for="group in permGroups" :key="group.key" class="perm-section">
        <header class="perm-section-title">{{ group.title }}</header>
        <NTree
          :checked-keys="selectedPermissionIds"
          :data="group.children"
          key-field="key"
          label-field="label"
          checkable
          default-expand-all
          block-line
          :indent="28"
          :node-props="permNodeProps"
          @update:checked-keys="onCheckedKeysUpdate"
        />
      </section>
    </NScrollbar>
  </NModal>
</template>

<style scoped>
.roles-target {
  margin-bottom: 12px;
}

.perm-filter {
  margin-bottom: 12px;
}

.perm-groups {
  border: 1px solid var(--color-border);
  border-radius: 4px;
}

.perm-groups :deep(.n-scrollbar-content) {
  padding: 4px 10px 10px;
}

.perm-section + .perm-section {
  margin-top: 12px;
}

.perm-section-title {
  margin: 0 0 6px;
  padding: 8px 2px 6px;
  border-bottom: 1px solid var(--color-border);
  font-size: 13px;
  font-weight: 700;
  color: var(--color-text);
  line-height: 1.3;
}

.perm-section:first-child .perm-section-title {
  padding-top: 4px;
}

.perm-chip {
  flex-shrink: 0;
  font-size: 12px;
  line-height: 1;
  padding: 3px 7px;
  border-radius: 4px;
  letter-spacing: 0.02em;
}

.chip-menu {
  color: var(--color-primary);
  background: rgba(var(--color-primary-rgb), 0.12);
}

.chip-btn {
  color: var(--color-text-muted);
  background: rgba(var(--color-text-muted-rgb), 0.12);
}

.perm-rail {
  display: inline-block;
  width: 10px;
  height: 10px;
  border-left: 2px solid var(--mix-color-primary-35-color-border);
  border-bottom: 2px solid var(--mix-color-primary-35-color-border);
  border-bottom-left-radius: 3px;
  margin-top: -4px;
  opacity: 0.9;
}

.perm-groups :deep(.perm-node-menu .n-tree-node-content) {
  font-weight: 650;
}

.perm-groups :deep(.perm-node-btn .n-tree-node-content) {
  font-weight: 500;
  color: var(--color-text-secondary);
}

.perm-groups :deep(.perm-node-btn) {
  background: var(--mix-color-page-72-color-surface);
  border-radius: 4px;
}
</style>
