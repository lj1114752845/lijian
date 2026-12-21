<script setup lang="ts">
import { h, onMounted, reactive, ref } from 'vue'
import {
  NButton,
  NDataTable,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NModal,
  NSelect,
  NSpace,
  NSwitch,
  NTag,
  useMessage,
} from 'naive-ui'
import type { DataTableColumns, SelectOption } from 'naive-ui'
import {
  deleteKpiIndicator,
  listKpiIndicators,
  upsertKpiIndicator,
  type QcKpiIndicator,
} from '../api/kpiIndicators'
import { ApiError } from '../api/http'
import ConfirmDeleteButton from '../components/ConfirmDeleteButton.vue'

const message = useMessage()
const loading = ref(false)
const rows = ref<QcKpiIndicator[]>([])

const show = ref(false)
const saving = ref(false)
const isNew = ref(false)
const form = reactive({
  code: '',
  name: '',
  unitCode: 'PER_MILL',
  unitLabel: '‰',
  multiplier: 1000 as number,
  rateScale: 6 as number,
  direction: 'DOWN',
  enabled: true,
  sortOrder: 100 as number,
  description: '',
  calcProc: 'usp_qc_kpi_calc',
})

const unitOptions: SelectOption[] = [
  { label: '‰（PER_MILL）', value: 'PER_MILL' },
  { label: '%（PERCENT）', value: 'PERCENT' },
  { label: '件（COUNT）', value: 'COUNT' },
]
const directionOptions: SelectOption[] = [
  { label: '越低越好 DOWN', value: 'DOWN' },
  { label: '越高越好 UP', value: 'UP' },
]

async function load() {
  loading.value = true
  try {
    rows.value = await listKpiIndicators(true)
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function onUnitChange(v: string) {
  form.unitCode = v
  if (v === 'PER_MILL') {
    form.unitLabel = '‰'
    form.multiplier = 1000
    form.rateScale = 6
  } else if (v === 'PERCENT') {
    form.unitLabel = '%'
    form.multiplier = 100
    form.rateScale = 6
  } else {
    form.unitLabel = '件'
    form.multiplier = 1
    form.rateScale = 0
  }
}

function openEdit(row?: QcKpiIndicator) {
  isNew.value = !row
  if (row) {
    form.code = row.code
    form.name = row.label
    form.unitCode = row.unit
    form.unitLabel = row.unitLabel
    form.multiplier = Number(row.multiplier ?? 1)
    form.rateScale = Number(row.rateScale ?? 6)
    form.direction = row.direction || 'DOWN'
    form.enabled = row.enabled !== false
    form.sortOrder = Number(row.sortOrder ?? 100)
    form.description = row.formulaNote || ''
    form.calcProc = row.calcProc || 'usp_qc_kpi_calc'
  } else {
    form.code = ''
    form.name = ''
    onUnitChange('PER_MILL')
    form.direction = 'DOWN'
    form.enabled = true
    form.sortOrder = 100
    form.description = ''
    form.calcProc = 'usp_qc_kpi_calc'
  }
  show.value = true
}

async function onSave() {
  const code = form.code.trim().toUpperCase()
  if (!code) {
    message.warning('请填写指标码')
    return
  }
  if (!form.name.trim()) {
    message.warning('请填写名称')
    return
  }
  if (!form.calcProc.trim()) {
    message.warning('请填写核算存储过程')
    return
  }
  saving.value = true
  try {
    await upsertKpiIndicator({
      code,
      name: form.name.trim(),
      unitCode: form.unitCode,
      unitLabel: form.unitLabel,
      multiplier: form.multiplier,
      rateScale: form.rateScale,
      direction: form.direction,
      enabled: form.enabled,
      sortOrder: form.sortOrder,
      description: form.description.trim() || null,
      calcProc: form.calcProc.trim(),
    })
    message.success('已保存')
    show.value = false
    await load()
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}

async function onDelete(row: QcKpiIndicator) {
  try {
    await deleteKpiIndicator(row.code)
    message.success('已删除')
    await load()
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '删除失败')
  }
}

const columns: DataTableColumns<QcKpiIndicator> = [
  { title: '码', key: 'code', width: 110 },
  { title: '名称', key: 'label', width: 140, ellipsis: { tooltip: true } },
  {
    title: '启用',
    key: 'enabled',
    width: 64,
    render: (r) =>
      h(NTag, { size: 'small', type: r.enabled === false ? 'default' : 'success' }, () =>
        r.enabled === false ? '否' : '是',
      ),
  },
  {
    title: '核算过程',
    key: 'calcProc',
    minWidth: 180,
    ellipsis: { tooltip: true },
    render: (r) => r.calcProc || 'usp_qc_kpi_calc',
  },
  { title: '单位', key: 'unitLabel', width: 56 },
  { title: '倍率', key: 'multiplier', width: 72 },
  { title: '方向', key: 'direction', width: 72 },
  { title: 'rev', key: 'formulaRev', width: 56 },
  {
    title: '口径说明',
    key: 'formulaNote',
    minWidth: 160,
    ellipsis: { tooltip: true },
  },
  {
    title: '操作',
    key: 'op',
    width: 140,
    render: (r) =>
      h(NSpace, { size: 4 }, () => [
        h(NButton, { size: 'small', quaternary: true, onClick: () => openEdit(r) }, () => '编辑'),
        h(ConfirmDeleteButton, {
          content: `删除指标 ${r.code}？将同时删除其目标阈值；有核算记录则无法删除。`,
          onConfirm: () => void onDelete(r),
        }),
      ]),
  },
]

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="page">
    <div class="toolbar">
      <div class="title">质量指标公式</div>
      <NSpace>
        <NButton size="small" type="primary" @click="openEdit()">新增指标</NButton>
        <NButton size="small" :loading="loading" @click="load">刷新</NButton>
      </NSpace>
    </div>
    <p class="hint">
      分子分母口径在核算存储过程内实现（默认 usp_qc_kpi_calc，返回 indicator_code / numerator /
      denominator）。本页绑定过程名、单位倍率与启停；改过程后执行 installQcKpiProcedures，质控端草稿周期再核算。
    </p>
    <div class="body">
      <NDataTable
        :loading="loading"
        :columns="columns"
        :data="rows"
        :row-key="(r: QcKpiIndicator) => r.code"
        :bordered="false"
        size="small"
        flex-height
      />
    </div>

    <NModal
      v-model:show="show"
      preset="card"
      :title="isNew ? '新增指标' : '编辑指标'"
      style="width: min(560px, 96vw)"
    >
      <NForm label-placement="left" label-width="100">
        <NFormItem label="指标码" required>
          <NInput v-model:value="form.code" :disabled="!isNew" placeholder="如 NQI_07A" />
        </NFormItem>
        <NFormItem label="名称" required>
          <NInput v-model:value="form.name" />
        </NFormItem>
        <NFormItem label="核算过程" required>
          <NInput v-model:value="form.calcProc" placeholder="usp_qc_kpi_calc" />
        </NFormItem>
        <NFormItem label="单位">
          <NSelect
            :value="form.unitCode"
            :options="unitOptions"
            @update:value="(v: string) => onUnitChange(v)"
          />
        </NFormItem>
        <NFormItem label="倍率">
          <NInputNumber v-model:value="form.multiplier" :min="0.0001" style="width: 100%" />
        </NFormItem>
        <NFormItem label="方向">
          <NSelect v-model:value="form.direction" :options="directionOptions" />
        </NFormItem>
        <NFormItem label="排序">
          <NInputNumber v-model:value="form.sortOrder" style="width: 100%" />
        </NFormItem>
        <NFormItem label="启用">
          <NSwitch v-model:value="form.enabled" />
        </NFormItem>
        <NFormItem label="口径说明">
          <NInput v-model:value="form.description" type="textarea" :rows="2" />
        </NFormItem>
      </NForm>
      <template #footer>
        <NSpace justify="end">
          <NButton @click="show = false">取消</NButton>
          <NButton type="primary" :loading="saving" @click="onSave">保存</NButton>
        </NSpace>
      </template>
    </NModal>
  </div>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  overflow: hidden;
  background: var(--color-surface);
}
.toolbar {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 48px;
  padding: 0 16px;
  border-bottom: 1px solid var(--color-border);
}
.title {
  font-size: 14px;
  font-weight: 700;
}
.hint {
  flex-shrink: 0;
  margin: 0;
  padding: 8px 16px;
  font-size: 12px;
  color: var(--color-text-muted);
  border-bottom: 1px solid var(--color-border);
  line-height: 1.5;
}
.body {
  flex: 1 1 auto;
  min-height: 0;
  height: 0;
  padding: 12px 16px 16px;
  display: flex;
  flex-direction: column;
}
.body > .n-data-table {
  flex: 1;
  height: 100%;
}
</style>
