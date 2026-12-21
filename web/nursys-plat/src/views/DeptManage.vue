<script setup lang="ts">
import { computed, h, onMounted, reactive, ref, watch } from 'vue'
import {
  NButton,
  NCard,
  NDataTable,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NModal,
  NPopconfirm,
  NRadio,
  NRadioGroup,
  NSpace,
  NTag,
  NTreeSelect,
  useMessage,
} from 'naive-ui'
import type { DataTableColumns, DataTableRowKey, FormInst, FormRules, TreeSelectOption } from 'naive-ui'
import {
  createDept,
  deleteDept,
  listDepts,
  updateDept,
  updateDeptStatus,
} from '../api/dept'
import type { DeptRow } from '../api/dept'
import ConfirmDeleteButton from '../components/ConfirmDeleteButton.vue'

const message = useMessage()

const loading = ref(false)
const rows = ref<DeptRow[]>([])
const expandedKeys = ref<DataTableRowKey[]>([])

async function load() {
  loading.value = true
  try {
    rows.value = await listDepts()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载失败')
  } finally {
    loading.value = false
  }
}

onMounted(load)

/* ---------- 树形表格 ---------- */

interface DeptTableRow extends DeptRow {
  children?: DeptTableRow[]
}

/** 按 parentId 挂成树；排序按 sort_order, id */
const tableRows = computed<DeptTableRow[]>(() => {
  const all = rows.value.map((d) => ({ ...d }) as DeptTableRow)
  const byId = new Map(all.map((r) => [r.id, r]))
  const roots: DeptTableRow[] = []
  for (const row of all) {
    const parent = row.parentId != null ? byId.get(row.parentId) : undefined
    if (parent) {
      parent.children ??= []
      parent.children.push(row)
    } else {
      roots.push(row)
    }
  }
  const sortList = (list: DeptTableRow[]) => {
    list.sort((a, b) => a.sortOrder - b.sortOrder || a.id - b.id)
    for (const r of list) {
      if (r.children) sortList(r.children)
    }
  }
  sortList(roots)
  return roots
})

/* ---------- 新增 / 编辑 ---------- */

const showEdit = ref(false)
const editFormRef = ref<FormInst | null>(null)
const saving = ref(false)
const editingId = ref<number | null>(null)
const editForm = reactive({
  code: '',
  hisCode: '',
  name: '',
  type: 'DEPT',
  parentId: null as number | null,
  sortOrder: 0,
  remark: '',
})

const editRules: FormRules = {
  code: { required: true, message: '请输入科室编码', trigger: ['blur', 'input'] },
  name: { required: true, message: '请输入名称', trigger: ['blur', 'input'] },
}

/** 编辑时排除自身及全部下级，避免树成环 */
const excludedIds = computed(() => {
  const set = new Set<number>()
  if (editingId.value == null) return set
  set.add(editingId.value)
  const walk = (pid: number) => {
    for (const d of rows.value) {
      if (d.parentId === pid) {
        set.add(d.id)
        walk(d.id)
      }
    }
  }
  walk(editingId.value)
  return set
})

/** 上级可选：只列科室（DEPT） */
const parentOptions = computed<TreeSelectOption[]>(() =>
  rows.value
    .filter((d) => d.type === 'DEPT' && !excludedIds.value.has(d.id))
    .sort((a, b) => a.sortOrder - b.sortOrder || a.id - b.id)
    .map((d) => ({ value: d.id, label: `${d.name}（${d.code}）` })),
)

function openCreate(parentId: number | null = null) {
  editingId.value = null
  editForm.code = ''
  editForm.hisCode = ''
  editForm.name = ''
  editForm.type = parentId == null ? 'DEPT' : 'WARD'
  editForm.parentId = parentId
  editForm.sortOrder = 0
  editForm.remark = ''
  showEdit.value = true
}

watch(
  () => editForm.type,
  (t) => {
    if (t === 'DEPT') editForm.parentId = null
  },
)

function openEdit(row: DeptRow) {
  editingId.value = row.id
  editForm.code = row.code
  editForm.hisCode = row.hisCode || ''
  editForm.name = row.name
  editForm.type = row.type
  editForm.parentId = row.parentId
  editForm.sortOrder = row.sortOrder
  editForm.remark = row.remark || ''
  showEdit.value = true
}

async function submitEdit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate()
  } catch {
    return false
  }
  if (editForm.type === 'WARD' && editForm.parentId == null) {
    message.error('病区必须选择上级科室')
    return false
  }
  if (editForm.type === 'DEPT' && editForm.parentId != null) {
    message.error('科室不允许选择上级科室')
    return false
  }
  saving.value = true
  const payload = {
    hisCode: editForm.hisCode.trim() || null,
    name: editForm.name.trim(),
    parentId: editForm.type === 'DEPT' ? null : editForm.parentId,
    sortOrder: editForm.sortOrder,
    remark: editForm.remark.trim() || null,
  }
  try {
    if (editingId.value === null) {
      await createDept({ code: editForm.code.trim(), type: editForm.type, ...payload })
      message.success('已创建')
    } else {
      await updateDept(editingId.value, payload)
      message.success('已更新')
    }
    showEdit.value = false
    await load()
    return true
  } catch (error) {
    message.error(error instanceof Error ? error.message : '保存失败')
    return false
  } finally {
    saving.value = false
  }
}

/* ---------- 启用 / 停用 ---------- */

async function toggleStatus(row: DeptRow) {
  const next = row.enabled === 1 ? 0 : 1
  try {
    await updateDeptStatus(row.id, next)
    message.success(next === 1 ? '已启用' : '已停用')
    await load()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '操作失败')
  }
}

/* ---------- 删除 ---------- */

async function removeDept(row: DeptRow) {
  try {
    await deleteDept(row.id)
    message.success('已删除')
    await load()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '删除失败')
  }
}

function rowClassName(row: DeptTableRow) {
  const base = row.type === 'WARD' ? 'row-ward' : 'row-dept'
  return row.type === 'DEPT' && row.children?.length ? `${base} row-expandable` : base
}

function toggleExpand(id: DataTableRowKey) {
  const keys = expandedKeys.value
  expandedKeys.value = keys.includes(id) ? keys.filter((k) => k !== id) : [...keys, id]
}

/** 点击整行展开/收起；点操作按钮或箭头本身时不重复处理 */
function rowProps(row: DeptTableRow) {
  if (row.type !== 'DEPT' || !row.children?.length) return {}
  return {
    style: 'cursor: pointer',
    onClick(e: MouseEvent) {
      const el = e.target as HTMLElement | null
      if (!el) return
      if (el.closest('.n-data-table-expand-trigger')) return
      if (el.closest('.n-button, .n-base-popconfirm, button, a')) return
      toggleExpand(row.id)
    },
  }
}

/* ---------- 表格 ---------- */

const columns = computed<DataTableColumns<DeptTableRow>>(() => [
  {
    title: '名称',
    key: 'name',
    minWidth: 240,
    render(row) {
      const isWard = row.type === 'WARD'
      return h('div', { class: ['name-cell', isWard ? 'is-ward' : 'is-dept'] }, [
        isWard ? h('span', { class: 'ward-rail', 'aria-hidden': 'true' }) : null,
        h('div', { class: 'name-main' }, [
          h('span', { class: 'name-text' }, row.name),
          h(
            'span',
            { class: ['type-chip', isWard ? 'chip-ward' : 'chip-dept'] },
            isWard ? '病区' : '科室',
          ),
        ]),
      ])
    },
  },
  { title: '编码', key: 'code', width: 110 },
  {
    title: 'HIS 编码',
    key: 'hisCode',
    width: 120,
    render: (row) => h('span', { class: 'muted' }, row.hisCode || '—'),
  },
  {
    title: '来源',
    key: 'source',
    width: 72,
    render: (row) =>
      row.source === 'HIS'
        ? h(NTag, { size: 'small', type: 'info', bordered: false }, () => 'HIS')
        : h('span', { class: 'muted' }, '本地'),
  },
  {
    title: '账号数',
    key: 'userCount',
    width: 80,
    render: (row) => (row.userCount > 0 ? String(row.userCount) : h('span', { class: 'muted' }, '—')),
  },
  { title: '排序', key: 'sortOrder', width: 70 },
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
    title: '备注',
    key: 'remark',
    ellipsis: { tooltip: true },
    render: (row) => h('span', { class: 'muted' }, row.remark || '—'),
  },
  {
    title: '创建人',
    key: 'createName',
    width: 90,
    render: (row) => h('span', { class: 'muted' }, row.createName || '—'),
  },
  {
    title: '更新人',
    key: 'updateName',
    width: 90,
    render: (row) => h('span', { class: 'muted' }, row.updateName || '—'),
  },
  {
    title: '操作',
    key: 'actions',
    width: 228,
    render(row) {
      return h(NSpace, { size: 8 }, () => [
        row.type === 'DEPT'
          ? h(
              NButton,
              { size: 'small', quaternary: true, type: 'primary', onClick: () => openCreate(row.id) },
              () => '新增病区',
            )
          : null,
        h(
          NButton,
          { size: 'small', quaternary: true, type: 'primary', onClick: () => openEdit(row) },
          () => '编辑',
        ),
        row.enabled === 1
          ? h(
              NPopconfirm,
              { onPositiveClick: () => toggleStatus(row) },
              {
                trigger: () =>
                  h(NButton, { size: 'small', quaternary: true, type: 'warning' }, () => '停用'),
                default: () => `确认停用 ${row.name}？`,
              },
            )
          : h(
              NButton,
              { size: 'small', quaternary: true, type: 'success', onClick: () => toggleStatus(row) },
              () => '启用',
            ),
        h(ConfirmDeleteButton, {
          content: `确认删除 ${row.name}？删除后不可恢复。`,
          quaternary: true,
          text: false,
          onConfirm: () => removeDept(row),
        }),
      ])
    },
  },
])
</script>

<template>
  <NCard :bordered="false" class="page page-fill" title="科室维护">
    <template #header-extra>
      <NButton type="primary" @click="openCreate(null)">新增科室</NButton>
    </template>

    <div class="table-host">
      <NDataTable
        class="dept-table"
        :loading="loading"
        :columns="columns"
        :data="tableRows"
        :row-key="(row: DeptTableRow) => row.id"
        :row-class-name="rowClassName"
        :row-props="rowProps"
        :expanded-row-keys="expandedKeys"
        :indent="32"
        :scroll-x="1100"
        flex-height
        @update:expanded-row-keys="(keys) => (expandedKeys = keys)"
      />
    </div>

    <NModal
      v-model:show="showEdit"
      preset="dialog"
      :title="editingId === null ? '新增科室/病区' : '编辑科室/病区'"
      positive-text="保存"
      negative-text="取消"
      :loading="saving"
      @positive-click="submitEdit"
    >
      <NForm
        ref="editFormRef"
        :model="editForm"
        :rules="editRules"
        label-placement="left"
        label-width="90"
        label-align="right"
      >
        <NFormItem label="类型">
          <NRadioGroup v-model:value="editForm.type" :disabled="editingId !== null">
            <NRadio value="DEPT">科室</NRadio>
            <NRadio value="WARD">病区</NRadio>
          </NRadioGroup>
        </NFormItem>
        <NFormItem label="编码" path="code">
          <NInput
            v-model:value="editForm.code"
            :disabled="editingId !== null"
            placeholder="如 NK / NK1W"
          />
        </NFormItem>
        <NFormItem label="名称" path="name">
          <NInput v-model:value="editForm.name" />
        </NFormItem>
        <NFormItem label="HIS 编码">
          <NInput v-model:value="editForm.hisCode" placeholder="可选，对接 HIS 用" />
        </NFormItem>
        <NFormItem label="上级科室">
          <NTreeSelect
            v-model:value="editForm.parentId"
            :options="parentOptions"
            key-field="value"
            label-field="label"
            clearable
            :disabled="editForm.type === 'DEPT'"
            :placeholder="editForm.type === 'DEPT' ? '科室不可选上级' : '病区必须选择上级科室'"
          />
        </NFormItem>
        <NFormItem label="排序">
          <NInputNumber v-model:value="editForm.sortOrder" :min="0" :step="10" class="sort-input" />
        </NFormItem>
        <NFormItem label="备注">
          <NInput v-model:value="editForm.remark" type="textarea" :rows="2" />
        </NFormItem>
      </NForm>
    </NModal>
  </NCard>
</template>

<style scoped src="./DeptManage.css"></style>
