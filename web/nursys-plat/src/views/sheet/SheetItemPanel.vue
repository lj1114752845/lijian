<script setup lang="ts">
/**
 * 文书项：选中文书 → 列表 → 项表单 → 静态选项抽屉。
 * 预览/版式由父页面转给 SheetPreviewDesigner（本组件只发事件，不持有抽屉）。
 */
import { computed, reactive, ref } from 'vue'
import { NButton, NDataTable, NEmpty, NSelect, useMessage } from 'naive-ui'
import type { SelectOption } from 'naive-ui'
import { deleteSheetItem, listSheetItems } from '../../api/sheet'
import type { SheetItem } from '../../api/sheet'
import { listSheetLookups } from '../../api/lookup'
import type { SheetLookup } from '../../api/lookup'
import SheetItemFormModal from './SheetItemFormModal.vue'
import SheetItemOptionsDrawer from './SheetItemOptionsDrawer.vue'
import { buildSheetItemColumns, isSheetItemReadOnly } from './sheetItemColumns'

const message = useMessage()

const emit = defineEmits<{
  (e: 'open', kind: 'form-preview' | 'form-designer' | 'table-preview' | 'table-designer'): void
}>()

/* ---------- 文书项列表 ---------- */

const itemsLoading = ref(false)
const items = ref<SheetItem[]>([])
const sheetLookups = ref<SheetLookup[]>([])
const itemsPager = reactive({ page: 1, pageSize: 20, itemCount: 0 })
const itemsContext = reactive({
  code: '',
  name: '',
})

const sheetSelectOptions = computed<SelectOption[]>(() =>
  sheetLookups.value.map((s) => ({
    label: `${s.name}（${s.code}）`,
    value: s.code,
  })),
)

const hasSelectedSheet = computed(() => !!itemsContext.code)

async function loadSheetLookups() {
  try {
    sheetLookups.value = await listSheetLookups()
  } catch {
    sheetLookups.value = []
  }
}

async function loadItems() {
  if (!itemsContext.code) {
    items.value = []
    itemsPager.itemCount = 0
    return
  }
  itemsLoading.value = true
  try {
    const page = await listSheetItems(itemsContext.code, {
      page: itemsPager.page,
      pageSize: itemsPager.pageSize,
    })
    items.value = page.list
    itemsPager.itemCount = page.total
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载文书项失败')
    items.value = []
    itemsPager.itemCount = 0
  } finally {
    itemsLoading.value = false
  }
}

function reloadItems() {
  void loadItems()
}

const itemsPagination = computed(() => ({
  page: itemsPager.page,
  pageSize: itemsPager.pageSize,
  itemCount: itemsPager.itemCount,
  showSizePicker: true,
  pageSizes: [10, 20, 50, 100],
  prefix: ({ itemCount }: { itemCount: number | undefined }) => `共 ${itemCount ?? 0} 条`,
  onUpdatePage: (page: number) => {
    itemsPager.page = page
    void loadItems()
  },
  onUpdatePageSize: (pageSize: number) => {
    itemsPager.pageSize = pageSize
    itemsPager.page = 1
    void loadItems()
  },
}))

/* ---------- 选中文书 ---------- */

const optionsDrawerRef = ref<InstanceType<typeof SheetItemOptionsDrawer> | null>(null)

async function selectSheetByCode(code: string, name?: string) {
  const row = sheetLookups.value.find((s) => s.code === code)
  const resolved = name?.trim() || row?.name || ''
  if (!resolved && !row) {
    itemsContext.code = ''
    itemsContext.name = ''
    items.value = []
    optionsDrawerRef.value?.close()
    return
  }
  await selectSheet(code, resolved || code)
}

async function selectSheet(code: string, name: string) {
  itemsContext.code = code
  itemsContext.name = name
  itemsPager.page = 1
  optionsDrawerRef.value?.close()
  await loadItems()
}

async function onSheetSelectChange(code: string | null) {
  if (!code) {
    itemsContext.code = ''
    itemsContext.name = ''
    items.value = []
    optionsDrawerRef.value?.close()
    return
  }
  await selectSheetByCode(code)
}

/* ---------- 列表操作 ---------- */

async function removeItem(row: SheetItem) {
  try {
    await deleteSheetItem(itemsContext.code, row.code)
    message.success('文书项已删除')
    reloadItems()
    optionsDrawerRef.value?.closeIfItem(row.code)
  } catch (error) {
    message.error(error instanceof Error ? error.message : '删除失败')
  }
}

const itemColumns = computed(() =>
  buildSheetItemColumns({
    isReadOnly: isSheetItemReadOnly,
    onOptions: (row) => optionsDrawerRef.value?.open(row),
    onEdit: openEditItem,
    onRemove: removeItem,
  }),
)

/* ---------- 文书项表单 ---------- */

const showItemForm = ref(false)
const editingItem = ref<SheetItem | null>(null)

const nextSortOrder = computed(
  () => items.value.reduce((m, i) => Math.max(m, i.sortOrder), 0) + 10,
)

function openCreateItem() {
  if (!hasSelectedSheet.value) {
    message.warning('请先选择文书')
    return
  }
  editingItem.value = null
  showItemForm.value = true
}

function openEditItem(row: SheetItem) {
  editingItem.value = row
  showItemForm.value = true
}

/* ---------- 对外 ---------- */

/** 切到「文书项」标签时调用：刷新文书下拉 */
async function onActivate() {
  await loadSheetLookups()
}

/** 文书被删除后联动：删的是当前选中项则清空 */
async function afterSheetDeleted(code: string) {
  await loadSheetLookups()
  if (itemsContext.code === code) {
    itemsContext.code = ''
    itemsContext.name = ''
    items.value = []
    optionsDrawerRef.value?.close()
    return
  }
  await selectSheetByCode(itemsContext.code, itemsContext.name)
}

/** 预览/版式入口：抽屉在父页面（SheetPreviewDesigner），此处只发事件 */
function openFormPreviewCurrent() {
  if (!hasSelectedSheet.value) return
  emit('open', 'form-preview')
}

function openFormDesignerCurrent() {
  if (!hasSelectedSheet.value) return
  emit('open', 'form-designer')
}

function openTablePreviewCurrent() {
  if (!hasSelectedSheet.value) return
  emit('open', 'table-preview')
}

function openTableDesignerCurrent() {
  if (!hasSelectedSheet.value) return
  emit('open', 'table-designer')
}

defineExpose({
  onActivate,
  selectByCode: selectSheetByCode,
  afterSheetDeleted,
  selectedCode: () => itemsContext.code,
})
</script>

<template>
  <div id="sheet-items-host" class="tab-pane items-host">
    <div class="toolbar">
      <div class="toolbar-left">
        <span class="muted">文书</span>
        <NSelect
          :value="itemsContext.code || null"
          :options="sheetSelectOptions"
          clearable
          filterable
          placeholder="请选择文书"
          style="width: 280px"
          @update:value="onSheetSelectChange"
        />
        <NButton :disabled="!hasSelectedSheet" @click="openFormPreviewCurrent">文书预览</NButton>
        <NButton :disabled="!hasSelectedSheet" @click="openFormDesignerCurrent">文书版式</NButton>
        <NButton :disabled="!hasSelectedSheet" @click="openTablePreviewCurrent">表格预览</NButton>
        <NButton :disabled="!hasSelectedSheet" @click="openTableDesignerCurrent">表格版式</NButton>
      </div>
      <NButton type="primary" :disabled="!hasSelectedSheet" @click="openCreateItem">
        新增文书项
      </NButton>
    </div>

    <NEmpty
      v-if="!hasSelectedSheet"
      class="empty"
      description="请先选择文书，或从「文书」页点击「管理文书项」"
    />
    <div v-else class="table-host">
      <NDataTable
        class="items-table"
        remote
        :loading="itemsLoading"
        :columns="itemColumns"
        :data="items"
        :row-key="(row: SheetItem) => row.code"
        :pagination="itemsPagination"
        flex-height
      />
    </div>

    <SheetItemOptionsDrawer
      ref="optionsDrawerRef"
      :sheet-code="itemsContext.code"
      :sheet-name="itemsContext.name"
      :reload-items="reloadItems"
    />
  </div>

  <SheetItemFormModal
    v-model:show="showItemForm"
    :sheet-code="itemsContext.code"
    :sheet-lookups="sheetLookups"
    :item="editingItem"
    :next-sort-order="nextSortOrder"
    @saved="reloadItems"
  />
</template>

<style scoped>
.tab-pane {
  display: flex;
  flex-direction: column;
  gap: 12px;
  height: 100%;
  min-height: 0;
}

.items-host {
  position: relative;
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

.empty {
  padding: 48px 0;
}

.table-host {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.items-table {
  flex: 1;
  min-height: 0;
}
</style>
