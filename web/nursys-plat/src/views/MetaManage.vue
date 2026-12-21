<script setup lang="ts">
import { computed, h, onMounted, reactive, ref } from 'vue'
import {
  NButton,
  NCard,
  NColorPicker,
  NDataTable,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NModal,
  NPopconfirm,
  NSelect,
  NSpace,
  NSwitch,
  NTag,
  useMessage,
} from 'naive-ui'
import type { DataTableColumns, FormInst, FormRules, SelectOption } from 'naive-ui'
import {
  createMetadata,
  deleteMetadata,
  listMetadata,
  listMetadataCategories,
  updateMetadata,
  updateMetadataStatus,
  type MetadataRow,
} from '../api/metadata'
import ConfirmDeleteButton from '../components/ConfirmDeleteButton.vue'
import { reloadNurseLevelColors } from '../composables/useNurseLevelColors'
import { reloadRiskTagColors } from '../composables/useRiskTagColors'
import { normalizeCssColor, RISK_TAG_FALLBACK_BG } from '../data/riskTagDefaults'

const message = useMessage()
const loading = ref(false)
const rows = ref<MetadataRow[]>([])
const categories = ref<string[]>([])
const filterCategory = ref<string | null>(null)
const pager = reactive({ page: 1, pageSize: 20, itemCount: 0 })

const categoryOptions = computed<SelectOption[]>(() =>
  categories.value.map((code) => ({ label: code, value: code })),
)

async function loadCategories() {
  categories.value = await listMetadataCategories()
}

async function loadRows() {
  loading.value = true
  try {
    const page = await listMetadata({
      category: filterCategory.value,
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

function reloadRows() {
  void loadRows()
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
    void loadRows()
  },
  onUpdatePageSize: (pageSize: number) => {
    pager.pageSize = pageSize
    pager.page = 1
    void loadRows()
  },
}))

async function load() {
  try {
    await loadCategories()
    await loadRows()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载失败')
  }
}

function onFilterCategory(value: string | null) {
  filterCategory.value = value
  pager.page = 1
  void loadRows()
}

onMounted(load)

const showEdit = ref(false)
const editFormRef = ref<FormInst | null>(null)
const saving = ref(false)
const editingId = ref<number | null>(null)
const editForm = reactive({
  enabled: 1,
  category: null as string | null,
  code: '',
  name: '',
  unit: '',
  sortOrder: 0,
  reserved1: '',
  reserved2: '',
  remark: '',
})

const editRules: FormRules = {
  category: { required: true, message: '请选择类别', trigger: ['blur', 'change'] },
  code: { required: true, message: '请输入代码', trigger: ['blur', 'input'] },
  name: { required: true, message: '请输入名称', trigger: ['blur', 'input'] },
}

/** RISK_TAG / NURSE_LEVEL：保留1 = 列表/床卡背景色 #RRGGBB */
const isTagBgCategory = computed(
  () => editForm.category === 'RISK_TAG' || editForm.category === 'NURSE_LEVEL',
)

const tagBgPickerValue = computed({
  get: () => normalizeCssColor(editForm.reserved1) ?? RISK_TAG_FALLBACK_BG,
  set: (v: string) => {
    editForm.reserved1 = v
  },
})

function openCreate() {
  editingId.value = null
  editForm.enabled = 1
  editForm.category = filterCategory.value
  editForm.code = ''
  editForm.name = ''
  editForm.unit = ''
  editForm.sortOrder = 0
  editForm.reserved1 = ''
  editForm.reserved2 = ''
  editForm.remark = ''
  showEdit.value = true
}

function openEdit(row: MetadataRow) {
  editingId.value = row.id
  editForm.enabled = row.enabled
  editForm.category = row.category
  editForm.code = row.code
  editForm.name = row.name
  editForm.unit = row.unit || ''
  editForm.sortOrder = row.sortOrder
  editForm.reserved1 = row.reserved1 || ''
  editForm.reserved2 = row.reserved2 || ''
  editForm.remark = row.remark || ''
  showEdit.value = true
}

async function submitEdit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate()
  } catch {
    return false
  }
  saving.value = true
  try {
    const payload = {
      enabled: editForm.enabled,
      category: editForm.category!.trim(),
      code: editForm.code.trim(),
      name: editForm.name.trim(),
      unit: editForm.unit.trim() || null,
      sortOrder: editForm.sortOrder ?? 0,
      reserved1: editForm.reserved1.trim() || null,
      reserved2: editForm.reserved2.trim() || null,
      remark: editForm.remark.trim() || null,
    }
    if (editingId.value == null) {
      await createMetadata(payload)
      message.success('已新增')
    } else {
      await updateMetadata(editingId.value, payload)
      message.success('已更新')
    }
    if (payload.category === 'RISK_TAG') {
      void reloadRiskTagColors()
    }
    if (payload.category === 'NURSE_LEVEL') {
      void reloadNurseLevelColors()
    }
    await loadCategories()
    reloadRows()
    return true
  } catch (error) {
    message.error(error instanceof Error ? error.message : '保存失败')
    return false
  } finally {
    saving.value = false
  }
}

async function toggleStatus(row: MetadataRow) {
  const next = row.enabled === 1 ? 0 : 1
  try {
    await updateMetadataStatus(row.id, next)
    message.success(next === 1 ? '已启用' : '已停用')
    reloadRows()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '更新失败')
  }
}

async function removeRow(row: MetadataRow) {
  try {
    await deleteMetadata(row.id)
    message.success('已删除')
    await loadCategories()
    reloadRows()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '删除失败')
  }
}

const columns = computed<DataTableColumns<MetadataRow>>(() => [
  { title: '类别', key: 'category', width: 140 },
  { title: '代码', key: 'code', width: 120 },
  { title: '名称', key: 'name', width: 100 },
  { title: '单位', key: 'unit', width: 70 },
  { title: '排序', key: 'sortOrder', width: 70 },
  {
    title: '保留1',
    key: 'reserved1',
    width: 160,
    // 保留1 可能存整段 JSONata：单行省略，hover 看全文，避免撑高表格
    ellipsis: { tooltip: true },
    render(row) {
      if (row.category === 'RISK_TAG' || row.category === 'NURSE_LEVEL') {
        const bg = normalizeCssColor(row.reserved1) ?? RISK_TAG_FALLBACK_BG
        return h('span', { style: { display: 'inline-flex', alignItems: 'center', gap: '6px' } }, [
          h('span', {
            style: {
              width: '14px',
              height: '14px',
              borderRadius: '3px',
              background: bg,
              border: '1px solid rgba(0,0,0,0.12)',
              flexShrink: '0',
            },
          }),
          row.reserved1?.trim() || '（默认）',
        ])
      }
      // 多行脚本压成单行展示；全文见 hover tooltip / 编辑弹窗
      return (row.reserved1 || '').replace(/\s+/g, ' ').trim() || '—'
    },
  },
  {
    title: '备注',
    key: 'remark',
    ellipsis: { tooltip: true },
    render: (row) => row.remark || '—',
  },
  {
    title: '是否有效',
    key: 'enabled',
    width: 90,
    render(row) {
      return h(
        NTag,
        { size: 'small', type: row.enabled === 1 ? 'success' : 'default', bordered: false },
        () => (row.enabled === 1 ? '有效' : '无效'),
      )
    },
  },
  {
    title: '操作',
    key: 'actions',
    width: 200,
    render(row) {
      return h(NSpace, { size: 12 }, () => [
        h(
          NButton,
          { size: 'small', type: 'primary', text: true, onClick: () => openEdit(row) },
          () => '编辑',
        ),
        row.enabled === 1
          ? h(
              NPopconfirm,
              { onPositiveClick: () => toggleStatus(row) },
              {
                trigger: () =>
                  h(NButton, { size: 'small', type: 'warning', text: true }, () => '停用'),
                default: () => `确认停用 ${row.name}？`,
              },
            )
          : h(
              NButton,
              { size: 'small', type: 'success', text: true, onClick: () => toggleStatus(row) },
              () => '启用',
            ),
        h(ConfirmDeleteButton, {
          content: `确认删除元数据「${row.name}」？删除后不可恢复。`,
          onConfirm: () => removeRow(row),
        }),
      ])
    },
  },
])
</script>

<template>
  <NCard :bordered="false" class="page page-fill" title="元数据维护">
    <template #header-extra>
      <NButton type="primary" @click="openCreate">新增元数据</NButton>
    </template>

    <div class="filter-bar">
      <NSelect
        :value="filterCategory"
        :options="categoryOptions"
        clearable
        filterable
        placeholder="按类别筛选"
        style="width: 220px"
        @update:value="onFilterCategory"
      />
    </div>

    <div class="table-host">
      <NDataTable
        remote
        :loading="loading"
        :columns="columns"
        :data="rows"
        :row-key="(row: MetadataRow) => row.id"
        :pagination="pagination"
        :scroll-x="900"
        flex-height
      />
    </div>

    <NModal
      v-model:show="showEdit"
      preset="dialog"
      :title="editingId === null ? '【元数据】新增' : '【元数据】编辑'"
      positive-text="确认"
      negative-text="取消"
      :loading="saving"
      style="width: 520px"
      @positive-click="submitEdit"
    >
      <NForm
        ref="editFormRef"
        :model="editForm"
        :rules="editRules"
        label-placement="left"
        label-width="100"
        label-align="right"
      >
        <NFormItem label="是否有效">
          <NSwitch v-model:value="editForm.enabled" :checked-value="1" :unchecked-value="0" />
        </NFormItem>
        <NFormItem label="类别" path="category" required>
          <NSelect
            v-model:value="editForm.category"
            :options="categoryOptions"
            filterable
            tag
            clearable
            placeholder="请选择类别"
          />
        </NFormItem>
        <NFormItem label="代码" path="code" required>
          <NInput v-model:value="editForm.code" placeholder="请输入代码" />
        </NFormItem>
        <NFormItem label="名称" path="name" required>
          <NInput v-model:value="editForm.name" placeholder="请输入名称" />
        </NFormItem>
        <NFormItem label="单位">
          <NInput v-model:value="editForm.unit" placeholder="如 ℃、次/分、mmHg" />
        </NFormItem>
        <NFormItem label="排序">
          <NInputNumber v-model:value="editForm.sortOrder" :min="0" :step="10" class="sort-input" />
        </NFormItem>
        <NFormItem v-if="isTagBgCategory" label="背景色">
          <div class="risk-bg-edit">
            <NColorPicker v-model:value="tagBgPickerValue" :modes="['hex']" :show-alpha="false" />
            <NInput
              v-model:value="editForm.reserved1"
              placeholder="#RRGGBB，空则用程序默认色"
            />
          </div>
        </NFormItem>
        <NFormItem v-else label="保留1">
          <NInput v-model:value="editForm.reserved1" type="textarea" :rows="6" />
        </NFormItem>
        <NFormItem label="保留2">
          <NInput v-model:value="editForm.reserved2" type="textarea" :rows="2" />
        </NFormItem>
        <NFormItem label="备注">
          <NInput v-model:value="editForm.remark" type="textarea" :rows="3" placeholder="请输入备注" />
        </NFormItem>
      </NForm>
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

.sort-input {
  width: 100%;
}

.risk-bg-edit {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}
</style>
