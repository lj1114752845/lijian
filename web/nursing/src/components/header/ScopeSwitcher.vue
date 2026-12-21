<script setup lang="ts">
import { computed, h, ref, watch } from 'vue'
import { NIcon, NInput, NPopover, NTree, useMessage } from 'naive-ui'
import type { TreeOption } from 'naive-ui'
import { BusinessOutline, ChevronDownOutline } from '@vicons/ionicons5'
import { updateDefaultDept } from '../../api/auth'
import { ApiError } from '../../api/http'
import { injectSession } from '../../composables/useSession'
import type { UserScopeOption } from '../../api/types'

const emit = defineEmits<{
  scopeChanged: [scope: UserScopeOption]
}>()

const message = useMessage()
const { session, patchUser } = injectSession()
const switching = ref(false)
const scopePopoverShow = ref(false)
const scopePattern = ref('')

const scopes = computed(() => session.value?.user.scopes ?? [])
const currentScope = computed(() => {
  const list = scopes.value
  const id = session.value?.user.defaultDeptId
  if (id != null) {
    const hit = list.find((s) => s.id === id)
    if (hit) return hit
  }
  return list.find((s) => s.type.toUpperCase() === 'WARD') ?? list[0] ?? null
})
const deptLabel = computed(
  () => currentScope.value?.name || session.value?.user.defaultDeptName || '未绑定范围',
)
const deptTypeLabel = computed(() => {
  const t = currentScope.value?.type?.toUpperCase()
  if (t === 'WARD') return '当前病区'
  if (t === 'DEPT') return '当前科室'
  return '当前范围'
})
const canSwitchScope = computed(() => scopes.value.length > 1)

const selectedScopeKeys = computed(() =>
  currentScope.value != null ? [currentScope.value.id] : [],
)

/** 展开状态：打开弹层时只展开当前科室；之后允许手动展开/收起 */
const expandedScopeKeys = ref<Array<string | number>>([])

function syncExpandedToCurrent() {
  const cur = currentScope.value
  if (!cur) {
    expandedScopeKeys.value = []
    return
  }
  if (cur.type.toUpperCase() === 'DEPT') {
    expandedScopeKeys.value = [cur.id]
    return
  }
  if (cur.parentId != null) {
    expandedScopeKeys.value = [cur.parentId]
    return
  }
  expandedScopeKeys.value = []
}

function onTreeExpand(keys: Array<string | number>) {
  expandedScopeKeys.value = keys
}

const scopeTree = computed<TreeOption[]>(() => {
  const list = scopes.value
  const depts = list.filter((s) => s.type.toUpperCase() === 'DEPT')
  const wards = list.filter((s) => s.type.toUpperCase() === 'WARD')
  const deptIds = new Set(depts.map((d) => d.id))

  function leaf(s: UserScopeOption, kind: '科室' | '病区'): TreeOption {
    return {
      key: s.id,
      label: s.name,
      isLeaf: true,
      suffix: () => h('span', { class: 'scope-tree-tag' }, kind),
    }
  }

  const roots: TreeOption[] = depts.map((d) => {
    const children = wards.filter((w) => w.parentId === d.id).map((w) => leaf(w, '病区'))
    return {
      key: d.id,
      label: d.name,
      // 科室仅作分组展示，不允许选中作为工作范围
      disabled: true,
      isLeaf: children.length === 0,
      children: children.length ? children : undefined,
      suffix: () => h('span', { class: 'scope-tree-tag' }, '科室'),
    }
  })

  for (const w of wards) {
    if (w.parentId == null || !deptIds.has(w.parentId)) {
      roots.push(leaf(w, '病区'))
    }
  }
  return roots
})

async function applyScope(id: number) {
  if (id === currentScope.value?.id) {
    scopePopoverShow.value = false
    return
  }
  const next = scopes.value.find((s) => s.id === id)
  if (!next) return
  if (next.type.toUpperCase() !== 'WARD') {
    message.info('请选择具体病区')
    return
  }
  switching.value = true
  try {
    const user = await updateDefaultDept(id)
    patchUser(user)
    emit('scopeChanged', next)
    scopePopoverShow.value = false
    scopePattern.value = ''
    const kind = next.type.toUpperCase() === 'WARD' ? '病区' : '科室'
    message.success(`已切换至${kind}：${next.name}`)
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '切换失败')
  } finally {
    switching.value = false
  }
}

function onTreeSelect(keys: Array<string | number>) {
  const raw = keys[0]
  if (raw == null) return
  const id = typeof raw === 'number' ? raw : Number(raw)
  if (Number.isNaN(id)) return
  const target = scopes.value.find((s) => s.id === id)
  if (!target || target.type.toUpperCase() !== 'WARD') {
    message.info('请选择具体病区')
    return
  }
  void applyScope(id)
}

watch(scopePopoverShow, (show) => {
  if (show) {
    scopePattern.value = ''
    syncExpandedToCurrent()
  }
})

watch(currentScope, () => {
  if (scopePopoverShow.value) syncExpandedToCurrent()
})
</script>

<template>
  <NPopover
    v-model:show="scopePopoverShow"
    trigger="click"
    placement="bottom-end"
    :disabled="!canSwitchScope || switching"
    :show-arrow="false"
    style="padding: 0"
  >
    <template #trigger>
      <button
        type="button"
        class="scope-trigger"
        :class="{ interactive: canSwitchScope }"
        :disabled="switching"
        :title="canSwitchScope ? '点击切换科室或病区' : deptLabel"
      >
        <span class="scope-icon">
          <NIcon :component="BusinessOutline" :size="18" />
        </span>
        <span class="scope-body">
          <span class="scope-kicker">{{ deptTypeLabel }}</span>
          <span class="scope-name">{{ deptLabel }}</span>
        </span>
        <NIcon
          v-if="canSwitchScope"
          class="scope-caret"
          :component="ChevronDownOutline"
          :size="16"
        />
      </button>
    </template>
    <div class="scope-tree-panel">
      <NInput
        v-model:value="scopePattern"
        size="small"
        clearable
        placeholder="搜索病区"
        class="scope-tree-filter"
      />
      <NTree
        block-line
        selectable
        :data="scopeTree"
        :pattern="scopePattern"
        :show-irrelevant-nodes="false"
        :selected-keys="selectedScopeKeys"
        :expanded-keys="expandedScopeKeys"
        :cancelable="false"
        key-field="key"
        label-field="label"
        @update:selected-keys="onTreeSelect"
        @update:expanded-keys="onTreeExpand"
      />
    </div>
  </NPopover>
</template>

<style scoped>
.scope-trigger {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  max-width: 240px;
  min-height: 36px;
  padding: 4px 10px 4px 8px;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  background: var(--mix-color-primary-8-color-surface);
  color: var(--color-text);
  cursor: default;
}

.scope-trigger.interactive {
  cursor: pointer;
}

.scope-trigger.interactive:hover {
  border-color: var(--color-primary);
  background: var(--mix-color-primary-14-color-surface);
}

.scope-trigger:disabled {
  opacity: 0.7;
  cursor: wait;
}

.scope-icon {
  width: 28px;
  height: 28px;
  border-radius: 8px;
  display: grid;
  place-items: center;
  flex-shrink: 0;
  color: var(--color-primary);
  background: var(--mix-color-primary-16-white);
}

.scope-body {
  min-width: 0;
  display: flex;
  flex-direction: column;
  line-height: 1.15;
  text-align: left;
}

.scope-kicker {
  font-size: 12px;
  color: var(--color-text-muted);
  font-weight: 600;
}

.scope-name {
  font-size: 14px;
  font-weight: 800;
  color: var(--color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.scope-caret {
  color: var(--color-text-muted);
  flex-shrink: 0;
}

.scope-tree-panel {
  width: 280px;
  max-height: 360px;
  padding: 10px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  overflow: hidden;
}

.scope-tree-filter {
  flex-shrink: 0;
}

.scope-tree-panel :deep(.n-tree) {
  overflow: auto;
  max-height: 300px;
}
</style>

<style>
.scope-tree-tag {
  margin-left: 8px;
  font-size: 12px;
  color: var(--color-text-muted);
}
</style>
