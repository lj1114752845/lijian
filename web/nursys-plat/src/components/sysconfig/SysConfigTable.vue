<script setup lang="ts">
import { computed, h, onMounted, reactive, ref } from 'vue'
import {
  NButton,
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
  createSysConfig,
  deleteSysConfig,
  listSysConfig,
  listSysConfigGroups,
  updateSysConfig,
  type SysConfigRow,
} from '../../api/sysConfig'

const KNOWN_GROUPS = ['HOSPITAL', 'AUTH', 'TASK', 'MED_EXEC', 'TX', 'VITAL', 'QC', 'QC_CATEGORY', 'EXTRACT', 'SHEET']

const message = useMessage()
const loading = ref(false)
const rows = ref<SysConfigRow[]>([])
const groups = ref<string[]>([])
const filterGroup = ref<string | null>(null)
const pager = reactive({ page: 1, pageSize: 20, itemCount: 0 })

const groupOptions = computed<SelectOption[]>(() =>
  groups.value.map((code) => ({ label: code, value: code })),
)

const createGroupOptions = computed<SelectOption[]>(() => {
  const set = new Set([...KNOWN_GROUPS, ...groups.value])
  return [...set].sort().map((code) => ({ label: code, value: code }))
})

async function loadGroups() {
  groups.value = await listSysConfigGroups()
}

async function loadRows() {
  loading.value = true
  try {
    const page = await listSysConfig({
      group: filterGroup.value,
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
    await loadGroups()
    await loadRows()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载失败')
  }
}

function onFilterGroup(value: string | null) {
  filterGroup.value = value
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
  cfgGroup: '',
  cfgKey: '',
  cfgValue: '',
  name: '',
  remark: '',
  sortNo: 0,
})

const creating = computed(() => editingId.value == null && showEdit.value)

const editRules = computed<FormRules>(() => {
  const rules: FormRules = {
    name: { required: true, message: '请输入名称', trigger: ['blur', 'input'] },
  }
  if (creating.value) {
    rules.cfgGroup = { required: true, message: '请选择分组', trigger: ['blur', 'change'] }
    rules.cfgKey = { required: true, message: '请输入键', trigger: ['blur', 'input'] }
  }
  return rules
})

function openCreate() {
  editingId.value = null
  editForm.enabled = 1
  editForm.cfgGroup = filterGroup.value?.trim() || 'QC_CATEGORY'
  editForm.cfgKey = ''
  editForm.cfgValue = ''
  editForm.name = ''
  editForm.remark = ''
  editForm.sortNo = 0
  showEdit.value = true
}

function openEdit(row: SysConfigRow) {
  editingId.value = row.id
  editForm.enabled = row.enabled
  editForm.cfgGroup = row.cfgGroup
  editForm.cfgKey = row.cfgKey
  editForm.cfgValue = row.cfgValue ?? ''
  editForm.name = row.name
  editForm.remark = row.remark ?? ''
  editForm.sortNo = row.sortNo
  showEdit.value = true
}

async function submitEdit() {
  try {
    await editFormRef.value?.validate()
  } catch {
    return false
  }
  saving.value = true
  try {
    const id = editingId.value
    if (id == null) {
      await createSysConfig({
        cfgGroup: editForm.cfgGroup.trim(),
        cfgKey: editForm.cfgKey.trim(),
        enabled: editForm.enabled,
        name: editForm.name.trim(),
        cfgValue: editForm.cfgValue.trim() || null,
        remark: editForm.remark.trim() || null,
        sortNo: editForm.sortNo,
      })
      message.success('已新增')
      await loadGroups()
    } else {
      await updateSysConfig(id, {
        enabled: editForm.enabled,
        name: editForm.name.trim(),
        cfgValue: editForm.cfgValue.trim() || null,
        remark: editForm.remark.trim() || null,
        sortNo: editForm.sortNo,
      })
      message.success('已更新')
    }
    showEdit.value = false
    await loadRows()
    return true
  } catch (error) {
    message.error(error instanceof Error ? error.message : '保存失败')
    return false
  } finally {
    saving.value = false
  }
}

async function removeRow(row: SysConfigRow) {
  try {
    await deleteSysConfig(row.id)
    message.success('已删除')
    await loadRows()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '删除失败')
  }
}

const columns = computed<DataTableColumns<SysConfigRow>>(() => [
  { title: '分组', key: 'cfgGroup', width: 110 },
  { title: '键', key: 'cfgKey', width: 160 },
  { title: '名称', key: 'name', width: 160 },
  {
    title: '值',
    key: 'cfgValue',
    ellipsis: { tooltip: true },
    render: (row) => row.cfgValue || '—',
  },
  { title: '排序', key: 'sortNo', width: 70 },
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
    width: 140,
    render(row) {
      const actions = [
        h(
          NButton,
          { size: 'small', type: 'primary', text: true, onClick: () => openEdit(row) },
          () => '编辑',
        ),
      ]
      if (row.deletable) {
        actions.push(
          h(
            NPopconfirm,
            { onPositiveClick: () => removeRow(row) },
            {
              trigger: () =>
                h(NButton, { size: 'small', type: 'error', text: true }, () => '删除'),
              default: () => `删除 ${row.cfgGroup}.${row.cfgKey}？`,
            },
          ),
        )
      }
      return h(NSpace, { size: 12 }, () => actions)
    },
  },
])
</script>

<template>
  <div class="table-mode">
    <div class="filter-bar">
      <NSelect
        :value="filterGroup"
        :options="groupOptions"
        clearable
        filterable
        placeholder="按分组筛选"
        style="width: 220px"
        @update:value="onFilterGroup"
      />
      <NButton type="primary" @click="openCreate">新增</NButton>
    </div>
    <p class="hint">专业维护：任意分组均可新增、删除。删错程序键可能导致功能回落默认或失效。</p>

    <div class="table-host">
      <NDataTable
        remote
        :loading="loading"
        :columns="columns"
        :data="rows"
        :row-key="(row: SysConfigRow) => row.id"
        :pagination="pagination"
        :scroll-x="980"
        flex-height
      />
    </div>

    <NModal
      v-model:show="showEdit"
      preset="dialog"
      :title="editingId == null ? '【系统配置】新增' : '【系统配置】编辑'"
      positive-text="确认"
      negative-text="取消"
      :loading="saving"
      style="width: 560px"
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
        <NFormItem label="分组" path="cfgGroup" :required="editingId == null">
          <NSelect
            v-if="editingId == null"
            v-model:value="editForm.cfgGroup"
            :options="createGroupOptions"
            filterable
            tag
            placeholder="选已有或输入新分组"
          />
          <NInput v-else :value="editForm.cfgGroup" disabled />
        </NFormItem>
        <NFormItem label="键" path="cfgKey" :required="editingId == null">
          <NInput
            v-model:value="editForm.cfgKey"
            :disabled="editingId != null"
            placeholder="字母开头，字母数字下划线"
          />
        </NFormItem>
        <NFormItem label="名称" path="name" required>
          <NInput v-model:value="editForm.name" placeholder="请输入名称" />
        </NFormItem>
        <NFormItem label="配置值">
          <NInput
            v-model:value="editForm.cfgValue"
            type="textarea"
            :rows="3"
            placeholder="请输入配置值"
          />
        </NFormItem>
        <NFormItem label="排序">
          <NInputNumber v-model:value="editForm.sortNo" :min="0" :step="10" class="sort-input" />
        </NFormItem>
        <NFormItem label="备注">
          <NInput v-model:value="editForm.remark" type="textarea" :rows="2" placeholder="请输入备注" />
        </NFormItem>
      </NForm>
    </NModal>
  </div>
</template>

<style scoped>
.table-mode {
  flex: 1;
  min-height: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.filter-bar {
  display: flex;
  gap: 12px;
  align-items: center;
}
.hint {
  margin: 0;
  color: var(--n-text-color-3);
  font-size: 13px;
}
.sort-input {
  width: 140px;
}
</style>
