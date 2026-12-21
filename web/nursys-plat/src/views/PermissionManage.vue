<script setup lang="ts">
import { computed, h, onMounted, ref } from 'vue'
import { NCard, NDataTable, NInput, NSelect, NSpin, NSwitch, NTag, useMessage } from 'naive-ui'
import type { DataTableColumns, SelectOption } from 'naive-ui'
import { listPermissions, updatePermissionStatus } from '../api/user'
import type { PermissionRow } from '../api/user'
import { bucketByPermissionUiGroup } from '../data/permissionUiGroups'

const message = useMessage()

const loading = ref(false)
const rows = ref<PermissionRow[]>([])
const togglingIds = ref<Set<number>>(new Set())

const filterType = ref<number | null>(null)
const filterKeyword = ref('')
const filterEnabled = ref<number | null>(null)
const domainTab = ref<'CLINICAL' | 'QC' | 'PLAT'>('CLINICAL')
const domainTabs = [
  { key: 'CLINICAL' as const, label: '护理' },
  { key: 'QC' as const, label: '质控' },
  { key: 'PLAT' as const, label: '平台' },
]

const typeOptions: SelectOption[] = [
  { label: '菜单', value: 1 },
  { label: '按钮', value: 2 },
]
const enabledOptions: SelectOption[] = [
  { label: '启用', value: 1 },
  { label: '停用', value: 0 },
]

/** 按业务域三分查看；权限码与程序强绑定，本页不可改码。 */
async function load() {
  loading.value = true
  try {
    rows.value = await listPermissions(domainTab.value)
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function setDomain(d: 'CLINICAL' | 'QC' | 'PLAT') {
  if (domainTab.value === d) return
  domainTab.value = d
  void load()
}

onMounted(load)

const byId = computed(() => new Map(rows.value.map((r) => [r.id, r])))

function matchesFilter(p: PermissionRow): boolean {
  if (filterType.value != null && p.type !== filterType.value) return false
  if (filterEnabled.value != null && p.enabled !== filterEnabled.value) return false
  const kw = filterKeyword.value.trim().toLowerCase()
  if (!kw) return true
  const parentName = p.parentId != null ? (byId.value.get(p.parentId)?.name ?? '') : ''
  return (
    p.name.toLowerCase().includes(kw) ||
    p.code.toLowerCase().includes(kw) ||
    parentName.toLowerCase().includes(kw) ||
    (p.path ?? '').toLowerCase().includes(kw)
  )
}

/** 菜单在前、同父按钮紧随；再按 UI 分组（仅展示，不改库）。 */
const orderedRows = computed(() => {
  const menus = rows.value
    .filter((p) => p.type === 1)
    .sort((a, b) => a.sortOrder - b.sortOrder || a.id - b.id)
  const buttons = rows.value
    .filter((p) => p.type === 2)
    .sort((a, b) => a.sortOrder - b.sortOrder || a.id - b.id)

  const out: PermissionRow[] = []
  const attached = new Set<number>()
  for (const m of menus) {
    out.push(m)
    for (const b of buttons) {
      if (b.parentId === m.id) {
        out.push(b)
        attached.add(b.id)
      }
    }
  }
  for (const b of buttons) {
    if (!attached.has(b.id)) out.push(b)
  }
  return out.filter(matchesFilter)
})

/** title 分区：临床业务 / 交班 / … */
const groupedRows = computed(() =>
  bucketByPermissionUiGroup(orderedRows.value, (p) => p.code),
)

const summary = computed(() => {
  const list = orderedRows.value
  const menu = list.filter((p) => p.type === 1).length
  const btn = list.filter((p) => p.type === 2).length
  return `共 ${list.length} 项（菜单 ${menu} · 按钮 ${btn}）`
})

async function onToggleEnabled(row: PermissionRow, next: boolean) {
  const enabled = next ? 1 : 0
  if (row.enabled === enabled) return
  togglingIds.value = new Set(togglingIds.value).add(row.id)
  try {
    await updatePermissionStatus(row.id, enabled)
    const hit = rows.value.find((r) => r.id === row.id)
    if (hit) hit.enabled = enabled
    message.success(enabled === 1 ? '已启用' : '已停用（角色绑定保留，登录后不再生效）')
  } catch (error) {
    message.error(error instanceof Error ? error.message : '更新失败')
  } finally {
    const nextSet = new Set(togglingIds.value)
    nextSet.delete(row.id)
    togglingIds.value = nextSet
  }
}

const columns = computed<DataTableColumns<PermissionRow>>(() => [
  {
    title: '类型',
    key: 'type',
    width: 72,
    render(row) {
      return h(
        NTag,
        {
          size: 'small',
          bordered: false,
          type: row.type === 1 ? 'info' : 'default',
        },
        () => (row.type === 1 ? '菜单' : '按钮'),
      )
    },
  },
  {
    title: '名称',
    key: 'name',
    minWidth: 180,
    render(row) {
      return h(
        'span',
        { class: row.type === 1 ? 'name-menu' : 'name-btn' },
        row.name,
      )
    },
  },
  { title: '编码', key: 'code', width: 200, ellipsis: { tooltip: true } },
  {
    title: '上级',
    key: 'parentId',
    width: 140,
    render(row) {
      if (row.parentId == null) return '—'
      const parent = byId.value.get(row.parentId)
      return parent ? parent.name : `#${row.parentId}`
    },
  },
  {
    title: '路由',
    key: 'path',
    width: 180,
    ellipsis: { tooltip: true },
    render: (row) => row.path || '—',
  },
  { title: '排序', key: 'sortOrder', width: 70 },
  {
    title: '启用',
    key: 'enabled',
    width: 100,
    render(row) {
      return h(NSwitch, {
        value: row.enabled === 1,
        loading: togglingIds.value.has(row.id),
        rubberBand: false,
        onUpdateValue: (v: boolean) => void onToggleEnabled(row, v),
      })
    },
  },
])

function rowClassName(row: PermissionRow) {
  return row.type === 2 ? 'row-btn' : 'row-menu'
}
</script>

<template>
  <NCard :bordered="false" class="page page-fill" title="权限维护">
    <template #header-extra>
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
    </template>

    <p class="hint">
      码与程序强绑定，不可改码/删除内置项。停用后角色绑定保留，但登录鉴权不再带上该码（需重新登录生效）。
    </p>

    <div class="filter-bar">
      <NSelect
        v-model:value="filterType"
        :options="typeOptions"
        clearable
        placeholder="类型"
        style="width: 120px"
      />
      <NSelect
        v-model:value="filterEnabled"
        :options="enabledOptions"
        clearable
        placeholder="状态"
        style="width: 120px"
      />
      <NInput
        v-model:value="filterKeyword"
        clearable
        placeholder="名称 / 编码 / 上级 / 路由"
        style="width: 260px"
      />
      <span class="summary">{{ summary }}</span>
    </div>

    <NSpin :show="loading">
      <div class="perm-scroll">
        <div v-if="!loading && groupedRows.length === 0" class="perm-empty">无匹配权限</div>
        <section v-for="g in groupedRows" :key="g.key" class="perm-section">
          <header class="perm-section-title">
            <span>{{ g.title }}</span>
            <span class="perm-section-count">{{ g.items.length }}</span>
          </header>
          <NDataTable
            class="perm-table"
            :columns="columns"
            :data="g.items"
            :row-key="(row: PermissionRow) => row.id"
            :row-class-name="rowClassName"
            size="small"
            :bordered="false"
            :single-line="false"
            :scroll-x="980"
          />
        </section>
      </div>
    </NSpin>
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

.hint {
  margin: 0 0 12px;
  font-size: 13px;
  color: var(--color-text-muted);
  line-height: 1.5;
}

.filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}

.summary {
  font-size: 12px;
  color: var(--color-text-muted);
  margin-left: auto;
}

.perm-scroll {
  max-height: calc(100vh - var(--header-h, 56px) - 230px);
  overflow: auto;
  padding-right: 2px;
}

.perm-section + .perm-section {
  margin-top: 16px;
}

.perm-section-title {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin: 0 0 8px;
  padding: 0 2px 6px;
  border-bottom: 1px solid var(--color-border);
  font-size: 13px;
  font-weight: 700;
  color: var(--color-text);
  line-height: 1.3;
}

.perm-section-count {
  font-size: 12px;
  font-weight: 500;
  color: var(--color-text-muted);
}

.perm-empty {
  padding: 48px 0;
  text-align: center;
  font-size: 13px;
  color: var(--color-text-muted);
}

.name-menu {
  font-weight: 650;
  color: var(--color-text);
}

.name-btn {
  font-weight: 500;
  color: var(--color-text-secondary);
  padding-left: 12px;
}

.perm-table :deep(.n-data-table-td) {
  padding-top: 8px;
  padding-bottom: 8px;
}

.perm-table :deep(tr.row-btn td) {
  background: var(--mix-color-page-72-color-surface);
}

.perm-table :deep(tr.row-btn td:first-child) {
  box-shadow: inset 3px 0 0 rgba(var(--color-primary-rgb), 0.22);
}
</style>
