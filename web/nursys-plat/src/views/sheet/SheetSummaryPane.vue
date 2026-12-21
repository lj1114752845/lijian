<script setup lang="ts">
/**
 * 文书列表：分类/关键字筛选 + 分页表 + 行内操作。
 * 预览/版式/表单/导入由父页或兄弟组件承接，本组件只发事件。
 */
import { computed, h, onMounted, reactive, ref } from 'vue'
import {
  NButton,
  NDataTable,
  NInput,
  NPopconfirm,
  NSelect,
  NSpace,
  NTag,
  useMessage,
} from 'naive-ui'
import type { DataTableColumns, SelectOption } from 'naive-ui'
import { listSheetSummaries } from '../../api/sheet'
import type { SheetSummary } from '../../api/sheet'
import { listMetadataLookups } from '../../api/lookup'
import type { MetadataLookup } from '../../api/lookup'
import { formatDateTime, formatPersonName } from '../../utils/format'

const props = defineProps<{
  exporting: boolean
}>()

const emit = defineEmits<{
  exportCodes: [codes: string[], nameHint: string]
  exportPage: []
  openImport: []
  openCreate: []
  openEdit: [row: SheetSummary]
  toggleStatus: [row: SheetSummary]
  remove: [row: SheetSummary]
  manageItems: [row: SheetSummary]
  formPreview: [code: string]
  formDesigner: [code: string]
  tablePreview: [code: string]
  tableDesigner: [code: string]
}>()

const message = useMessage()

const loading = ref(false)
const summaries = ref<SheetSummary[]>([])
const categoryFilter = ref<string | null>(null)
const summaryKeyword = ref('')
const sheetCategories = ref<MetadataLookup[]>([])
const summaryPager = reactive({ page: 1, pageSize: 20, itemCount: 0 })

const categoryOptions = computed<SelectOption[]>(() =>
  sheetCategories.value.map((c) => ({ label: `${c.name}（${c.code}）`, value: c.code })),
)
const categoryNameByCode = computed(() => {
  const m = new Map<string, string>()
  for (const c of sheetCategories.value) m.set(c.code, c.name)
  return m
})

async function loadSummaries() {
  loading.value = true
  try {
    const page = await listSheetSummaries({
      category: categoryFilter.value,
      q: summaryKeyword.value.trim() || null,
      page: summaryPager.page,
      pageSize: summaryPager.pageSize,
    })
    summaries.value = page.list
    summaryPager.itemCount = page.total
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载失败')
    summaries.value = []
    summaryPager.itemCount = 0
  } finally {
    loading.value = false
  }
}

function reload() {
  void loadSummaries()
}

const summaryPagination = computed(() => ({
  page: summaryPager.page,
  pageSize: summaryPager.pageSize,
  itemCount: summaryPager.itemCount,
  showSizePicker: true,
  pageSizes: [10, 20, 50, 100],
  prefix: ({ itemCount }: { itemCount: number | undefined }) => `共 ${itemCount ?? 0} 条`,
  onUpdatePage: (page: number) => {
    summaryPager.page = page
    void loadSummaries()
  },
  onUpdatePageSize: (pageSize: number) => {
    summaryPager.pageSize = pageSize
    summaryPager.page = 1
    void loadSummaries()
  },
}))

async function loadCategories() {
  try {
    sheetCategories.value = await listMetadataLookups('SHEET_CATEGORY')
  } catch {
    sheetCategories.value = []
  }
}

onMounted(async () => {
  await loadCategories()
  await loadSummaries()
})

function onCategoryFilterChange(value: string | null) {
  categoryFilter.value = value
  summaryPager.page = 1
  void loadSummaries()
}

function onSummaryKeywordSearch() {
  summaryPager.page = 1
  void loadSummaries()
}

function onSummaryKeywordClear() {
  summaryKeyword.value = ''
  summaryPager.page = 1
  void loadSummaries()
}

const sheetColumns = computed<DataTableColumns<SheetSummary>>(() => [
  { title: '编码', key: 'code', width: 140 },
  { title: '名称', key: 'name', ellipsis: { tooltip: true } },
  {
    title: '分类',
    key: 'category',
    width: 140,
    render: (row) => {
      if (!row.category) return '—'
      const name = row.categoryName || categoryNameByCode.value.get(row.category)
      return name ? `${name}` : row.category
    },
  },
  {
    title: '状态',
    key: 'enabled',
    width: 80,
    render(row) {
      return h(
        NTag,
        { size: 'small', type: row.enabled === 1 ? 'success' : 'default', bordered: false },
        () => (row.enabled === 1 ? '启用' : '停用'),
      )
    },
  },
  {
    title: '创建人',
    key: 'createName',
    width: 90,
    render: (row) => formatPersonName(row.createName),
  },
  {
    title: '更新人',
    key: 'updateName',
    width: 90,
    render: (row) => formatPersonName(row.updateName),
  },
  {
    title: '更新时间',
    key: 'updateTime',
    width: 150,
    render: (row) => formatDateTime(row.updateTime),
  },
  {
    title: '操作',
    key: 'actions',
    width: 580,
    render(row) {
      return h(NSpace, { size: 8 }, () => [
        h(
          NButton,
          {
            size: 'small',
            quaternary: true,
            onClick: () => emit('exportCodes', [row.code], row.code),
          },
          () => '导出',
        ),
        h(
          NButton,
          {
            size: 'small',
            quaternary: true,
            type: 'info',
            onClick: () => emit('formPreview', row.code),
          },
          () => '文书预览',
        ),
        h(
          NButton,
          {
            size: 'small',
            quaternary: true,
            onClick: () => emit('formDesigner', row.code),
          },
          () => '文书版式',
        ),
        h(
          NButton,
          {
            size: 'small',
            quaternary: true,
            type: 'info',
            onClick: () => emit('tablePreview', row.code),
          },
          () => '表格预览',
        ),
        h(
          NButton,
          {
            size: 'small',
            quaternary: true,
            onClick: () => emit('tableDesigner', row.code),
          },
          () => '表格版式',
        ),
        h(
          NButton,
          {
            size: 'small',
            quaternary: true,
            type: 'primary',
            onClick: () => emit('manageItems', row),
          },
          () => '管理文书项',
        ),
        h(
          NButton,
          { size: 'small', quaternary: true, type: 'primary', onClick: () => emit('openEdit', row) },
          () => '编辑',
        ),
        row.enabled === 1
          ? h(
              NPopconfirm,
              { onPositiveClick: () => emit('toggleStatus', row) },
              {
                trigger: () =>
                  h(NButton, { size: 'small', quaternary: true, type: 'warning' }, () => '停用'),
                default: () => `确认停用 ${row.name}？`,
              },
            )
          : h(
              NButton,
              {
                size: 'small',
                quaternary: true,
                type: 'success',
                onClick: () => emit('toggleStatus', row),
              },
              () => '启用',
            ),
        h(
          NPopconfirm,
          { onPositiveClick: () => emit('remove', row) },
          {
            trigger: () =>
              h(NButton, { size: 'small', quaternary: true, type: 'error' }, () => '删除'),
            default: () => `确认删除 ${row.name}？有填写记录时无法删除。`,
          },
        ),
      ])
    },
  },
])

defineExpose({
  summaries,
  pageNo: () => summaryPager.page,
  reload,
  categoryOptions,
})
</script>

<template>
  <div class="tab-pane">
    <div class="toolbar">
      <div class="toolbar-left">
        <span class="muted">分类</span>
        <NSelect
          :value="categoryFilter"
          :options="categoryOptions"
          clearable
          filterable
          placeholder="全部"
          style="width: 200px"
          @update:value="onCategoryFilterChange"
        />
        <NInput
          v-model:value="summaryKeyword"
          clearable
          placeholder="编码 / 名称"
          style="width: 200px"
          @keyup.enter="onSummaryKeywordSearch"
          @clear="onSummaryKeywordClear"
        />
        <NButton @click="onSummaryKeywordSearch">搜索</NButton>
      </div>
      <NSpace>
        <NButton :loading="props.exporting" :disabled="!summaries.length" @click="emit('exportPage')">
          导出本页
        </NButton>
        <NButton @click="emit('openImport')">导入</NButton>
        <NButton type="primary" @click="emit('openCreate')">新建文书</NButton>
      </NSpace>
    </div>
    <div class="table-host">
      <NDataTable
        class="sheet-table"
        remote
        :loading="loading"
        :columns="sheetColumns"
        :data="summaries"
        :row-key="(row: SheetSummary) => row.code"
        :pagination="summaryPagination"
        flex-height
      />
    </div>
  </div>
</template>

<style scoped>
.tab-pane {
  display: flex;
  flex-direction: column;
  gap: 12px;
  height: 100%;
  min-height: 0;
}

.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-shrink: 0;
}

.toolbar-left {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.muted {
  color: var(--color-text-muted);
  font-size: 13px;
}

.table-host {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.sheet-table {
  flex: 1;
  min-height: 0;
}
</style>
