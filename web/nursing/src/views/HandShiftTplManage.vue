<script setup lang="ts">
import { h, onMounted, reactive, ref, watch } from 'vue'
import {
  NButton,
  NCard,
  NDataTable,
  NEmpty,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NModal,
  NPopconfirm,
  NSelect,
  NSpace,
  NTag,
  NTimePicker,
  useMessage,
} from 'naive-ui'
import type { DataTableColumns, FormInst, FormRules } from 'naive-ui'
import {
  clearWardHandShiftTemplates,
  createHandShiftTpl,
  deleteHandShiftTpl,
  listHandShiftTemplates,
  updateHandShiftTpl,
} from '../api/handover'
import { ApiError } from '../api/http'
import ConfirmDeleteButton from '../components/ConfirmDeleteButton.vue'
import MaintainWardPicker from '../components/MaintainWardPicker.vue'
import { useMaintainWard } from '../composables/useMaintainWard'
import type { HandShiftTpl, UpsertHandShiftTplPayload } from '../types/handover'
import NurseLoading from '../components/NurseLoading.vue'

const message = useMessage()
const loadingGlobal = ref(false)
const loadingWard = ref(false)
const saving = ref(false)

const globalRows = ref<HandShiftTpl[]>([])
const wardRows = ref<HandShiftTpl[]>([])
const { wardCode } = useMaintainWard()

const showEdit = ref(false)
const editingId = ref<number | null>(null)
const editScope = ref<'GLOBAL' | 'WARD'>('GLOBAL')
const formRef = ref<FormInst | null>(null)
const form = reactive({
  code: '',
  name: '',
  sortOrder: 10,
  startTime: '08:00' as string | null,
  endTime: '16:00' as string | null,
  enabled: 1,
})

const formRules: FormRules = {
  code: { required: true, message: '请输入编码', trigger: 'blur' },
  name: { required: true, message: '请输入名称', trigger: 'blur' },
  startTime: { required: true, type: 'string', message: '请选择开始时间', trigger: ['blur', 'change'] },
  endTime: { required: true, type: 'string', message: '请选择结束时间', trigger: ['blur', 'change'] },
}

const enabledOptions = [
  { label: '启用', value: 1 },
  { label: '停用', value: 0 },
]

async function loadGlobal() {
  loadingGlobal.value = true
  try {
    globalRows.value = await listHandShiftTemplates('GLOBAL')
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '加载全院班次失败')
  } finally {
    loadingGlobal.value = false
  }
}

async function loadWard() {
  if (!wardCode.value) {
    wardRows.value = []
    return
  }
  loadingWard.value = true
  try {
    wardRows.value = await listHandShiftTemplates('WARD', wardCode.value)
  } catch (e) {
    wardRows.value = []
    message.error(e instanceof ApiError ? e.message : '加载病区班次失败')
  } finally {
    loadingWard.value = false
  }
}

onMounted(async () => {
  await loadGlobal()
})

watch(wardCode, () => {
  void loadWard()
})

function openCreate(scope: 'GLOBAL' | 'WARD') {
  if (scope === 'WARD' && !wardCode.value) {
    message.warning('请先选择病区')
    return
  }
  editingId.value = null
  editScope.value = scope
  form.code = ''
  form.name = ''
  form.sortOrder = (scope === 'GLOBAL' ? globalRows.value.length : wardRows.value.length) * 10 + 10
  form.startTime = '08:00'
  form.endTime = '16:00'
  form.enabled = 1
  showEdit.value = true
}

function openEdit(row: HandShiftTpl) {
  editingId.value = row.id
  editScope.value = row.scope === 'WARD' ? 'WARD' : 'GLOBAL'
  form.code = row.code
  form.name = row.name
  form.sortOrder = row.sortOrder
  form.startTime = row.startTime
  form.endTime = row.endTime
  form.enabled = row.enabled
  showEdit.value = true
}

async function submitEdit() {
  await formRef.value?.validate()
  if (!form.startTime || !form.endTime) {
    message.warning('请选择开始与结束时间')
    return false
  }
  const payload: UpsertHandShiftTplPayload = {
    scope: editScope.value,
    wardCode: editScope.value === 'WARD' ? wardCode.value : null,
    code: form.code.trim().toUpperCase(),
    name: form.name.trim(),
    sortOrder: form.sortOrder,
    startTime: form.startTime,
    endTime: form.endTime,
    enabled: form.enabled,
  }
  saving.value = true
  try {
    if (editingId.value == null) {
      await createHandShiftTpl(payload)
      message.success('已新增')
    } else {
      await updateHandShiftTpl(editingId.value, payload)
      message.success('已保存')
    }
    showEdit.value = false
    if (editScope.value === 'GLOBAL') await loadGlobal()
    else await loadWard()
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '保存失败')
    return false
  } finally {
    saving.value = false
  }
}

async function removeRow(row: HandShiftTpl) {
  try {
    await deleteHandShiftTpl(row.id)
    message.success('已删除')
    if (row.scope === 'WARD') await loadWard()
    else await loadGlobal()
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '删除失败')
  }
}

async function clearWard() {
  if (!wardCode.value) return
  try {
    await clearWardHandShiftTemplates(wardCode.value)
    message.success('已清除病区覆盖，将使用全院默认')
    await loadWard()
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '清除失败')
  }
}

function buildColumns(): DataTableColumns<HandShiftTpl> {
  return [
    { title: '编码', key: 'code', width: 110 },
    { title: '名称', key: 'name', width: 120 },
    {
      title: '时段',
      key: 'time',
      width: 140,
      render: (row) => `${row.startTime} – ${row.endTime}`,
    },
    { title: '排序', key: 'sortOrder', width: 80 },
    {
      title: '状态',
      key: 'enabled',
      width: 90,
      render: (row) =>
        h(
          NTag,
          { size: 'small', type: row.enabled === 1 ? 'success' : 'default', bordered: false },
          () => (row.enabled === 1 ? '启用' : '停用'),
        ),
    },
    {
      title: '操作',
      key: 'actions',
      width: 160,
      render: (row) =>
        h(NSpace, { size: 10 }, () => [
          h(
            NButton,
            { size: 'small', type: 'primary', text: true, onClick: () => openEdit(row) },
            () => '编辑',
          ),
          h(ConfirmDeleteButton, {
            content: `确认删除班次「${row.name}」？删除后不可恢复。`,
            onConfirm: () => removeRow(row),
          }),
        ]),
    },
  ]
}

const globalColumns = buildColumns()
const wardColumns = buildColumns()
</script>

<template>
  <div class="page page-fill tpl-page">
    <NCard :bordered="false" title="交班班次" class="block">
      <p class="hint">
        全院默认一套班次；某病区单独配置后，该病区交班只认病区覆盖（整套替换，不与全院混拼）。时间用于建议「当前班」，不卡死开单时刻。
      </p>
    </NCard>

    <NCard :bordered="false" title="全院默认" class="block">
      <template #header-extra>
        <NButton type="primary" @click="openCreate('GLOBAL')">新增班次</NButton>
      </template>
      <NDataTable
        :loading="loadingGlobal"
        :columns="globalColumns"
        :data="globalRows"
        :row-key="(r: HandShiftTpl) => r.id"
        :pagination="false"
      >
        <template #loading><NurseLoading :size="88" text="加载中…" /></template>
      </NDataTable>
    </NCard>

    <NCard :bordered="false" title="病区覆盖" class="block grow">
      <template #header-extra>
        <NSpace>
          <MaintainWardPicker :width="280" />
          <NButton :disabled="!wardCode" @click="openCreate('WARD')">新增班次</NButton>
          <NPopconfirm :disabled="!wardRows.length" @positive-click="clearWard">
            <template #trigger>
              <NButton :disabled="!wardRows.length" secondary type="warning">
                清除覆盖
              </NButton>
            </template>
            清除后该病区将改用全院默认，确认？
          </NPopconfirm>
        </NSpace>
      </template>
      <NEmpty
        v-if="wardCode && !loadingWard && !wardRows.length"
        description="本病区未配置覆盖，交班时使用全院默认"
        class="empty"
      />
      <NDataTable
        v-else
        :loading="loadingWard"
        :columns="wardColumns"
        :data="wardRows"
        :row-key="(r: HandShiftTpl) => r.id"
        :pagination="false"
      >
        <template #loading><NurseLoading :size="88" text="加载中…" /></template>
      </NDataTable>
    </NCard>

    <NModal
      v-model:show="showEdit"
      preset="dialog"
      :title="editingId == null ? '新增班次' : '编辑班次'"
      positive-text="保存"
      negative-text="取消"
      :loading="saving"
      style="width: 480px"
      @positive-click="submitEdit"
    >
      <NForm
        ref="formRef"
        :model="form"
        :rules="formRules"
        label-placement="left"
        label-width="88"
      >
        <NFormItem label="编码" path="code">
          <NInput
            v-model:value="form.code"
            placeholder="如 DAY / NIGHT"
            :disabled="editingId != null"
          />
        </NFormItem>
        <NFormItem label="名称" path="name">
          <NInput v-model:value="form.name" placeholder="如 白班" />
        </NFormItem>
        <NFormItem label="开始时间" path="startTime">
          <NTimePicker
            v-model:formatted-value="form.startTime"
            format="HH:mm"
            value-format="HH:mm"
            :actions="['confirm']"
            placeholder="选择开始时间"
            style="width: 100%"
          />
        </NFormItem>
        <NFormItem label="结束时间" path="endTime">
          <NTimePicker
            v-model:formatted-value="form.endTime"
            format="HH:mm"
            value-format="HH:mm"
            :actions="['confirm']"
            placeholder="选择结束时间（可跨日）"
            style="width: 100%"
          />
        </NFormItem>
        <NFormItem label="排序">
          <NInputNumber v-model:value="form.sortOrder" :min="0" :step="10" class="num" />
        </NFormItem>
        <NFormItem label="状态">
          <NSelect v-model:value="form.enabled" :options="enabledOptions" />
        </NFormItem>
      </NForm>
    </NModal>
  </div>
</template>

<style scoped>
.tpl-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 0;
  color: var(--color-text);
}

.block {
  flex-shrink: 0;
}

.block.grow {
  flex: 1;
  min-height: 0;
}

.hint {
  margin: 0;
  color: var(--color-text-secondary);
  font-size: 14px;
  line-height: 1.5;
}

.empty {
  padding: 32px 0;
}

.num {
  width: 140px;
}
</style>
