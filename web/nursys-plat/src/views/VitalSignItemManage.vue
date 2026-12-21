<script setup lang="ts">
/**
 * 体温单体征项：CHART 图内固定六项（可停用/上下限）；EXTRA 扩充项（只录表不进图）。
 */
import { computed, h, onMounted, ref } from 'vue'
import {
  NButton,
  NCard,
  NDataTable,
  NInput,
  NInputNumber,
  NModal,
  NSpace,
  NSwitch,
  NText,
  useMessage,
} from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import {
  listVitalSignItemConfigs,
  saveVitalSignItemConfigs,
  type SaveVitalSignItemPayload,
  type VitalSignItemConfig,
} from '../api/vitalSignItems'
import { ApiError } from '../api/http'
import ConfirmDeleteButton from '../components/ConfirmDeleteButton.vue'
import { useDirtyLeaveGuard } from '../composables/useDirtyLeaveGuard'

const CODE_RE = /^[a-z][a-z0-9_]{0,31}$/
const CHART_CODES = ['temp', 'pulse', 'hr', 'resp', 'bp', 'pain'] as const
/** 与后端 RESERVED_CODES 对齐：图内项 + 状态 + 常见日项目槽，EXTRA 不可占用 */
const RESERVED_CODES = new Set<string>([
  ...CHART_CODES,
  'status',
  'intake',
  'output',
  'urine',
  'stool',
  'drainage',
  'height',
  'weight',
  'allergy',
])
const CHART_DEFAULTS: Record<string, { name: string; unit: string; min: number; max: number; sort: number }> = {
  temp: { name: '体温', unit: '℃', min: 25, max: 47, sort: 10 },
  pulse: { name: '脉搏', unit: '次/分', min: 10, max: 300, sort: 20 },
  hr: { name: '心率', unit: '次/分', min: 10, max: 300, sort: 30 },
  resp: { name: '呼吸', unit: '次/分', min: 0, max: 120, sort: 40 },
  bp: { name: '血压', unit: 'mmHg', min: 0, max: 300, sort: 50 },
  pain: { name: '疼痛', unit: '分', min: 0, max: 10, sort: 60 },
}

type DraftRow = {
  code: string
  name: string
  kind: 'CHART' | 'EXTRA'
  unit: string
  valueMin: number | null
  valueMax: number | null
  enabled: boolean
  locked: boolean
}

const message = useMessage()
const loading = ref(false)
const saving = ref(false)
const rows = ref<DraftRow[]>([])
const savedJson = ref(JSON.stringify(rows.value))
const addOpen = ref(false)
const addDraft = ref({ code: '', name: '', unit: '' })

const dirty = computed(() => JSON.stringify(rows.value) !== savedJson.value)
useDirtyLeaveGuard(dirty)
const chartRows = computed(() => rows.value.filter((r) => r.kind === 'CHART'))
const extraRows = computed(() => rows.value.filter((r) => r.kind === 'EXTRA'))

function toDraft(c: VitalSignItemConfig): DraftRow {
  const kind = String(c.kind || 'EXTRA').toUpperCase() === 'CHART' ? 'CHART' : 'EXTRA'
  return {
    code: c.code.toLowerCase(),
    name: c.name,
    kind,
    unit: c.unit ?? '',
    valueMin: c.valueMin ?? null,
    valueMax: c.valueMax ?? null,
    enabled: c.enabled !== 0,
    locked: kind === 'CHART',
  }
}

function ensureChartRows(list: DraftRow[]): DraftRow[] {
  const by = new Map(list.map((r) => [r.code, r]))
  const charts = CHART_CODES.map((code) => {
    const cur = by.get(code)
    const def = CHART_DEFAULTS[code]
    if (cur && cur.kind === 'CHART') return { ...cur, locked: true }
    return {
      code,
      name: def.name,
      kind: 'CHART' as const,
      unit: def.unit,
      valueMin: def.min,
      valueMax: def.max,
      enabled: true,
      locked: true,
    }
  })
  const extras = list.filter((r) => r.kind === 'EXTRA' && !(CHART_CODES as readonly string[]).includes(r.code))
  return [...charts, ...extras]
}

function fromServer(list: VitalSignItemConfig[]): DraftRow[] {
  return ensureChartRows(
    [...list]
      .sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0) || a.code.localeCompare(b.code))
      .map(toDraft),
  )
}

async function load() {
  loading.value = true
  try {
    const list = await listVitalSignItemConfigs()
    rows.value = fromServer(list)
    savedJson.value = JSON.stringify(rows.value)
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '加载体征配置失败')
  } finally {
    loading.value = false
  }
}

function openAdd() {
  addDraft.value = { code: '', name: '', unit: '' }
  addOpen.value = true
}

function confirmAdd() {
  const code = addDraft.value.code.trim().toLowerCase()
  if (!CODE_RE.test(code)) {
    message.warning('写入码：小写字母开头，字母数字下划线，最长 32')
    return
  }
  if (RESERVED_CODES.has(code) || rows.value.some((r) => r.code === code)) {
    message.warning('写入码已占用或为系统保留码')
    return
  }
  const name = addDraft.value.name.trim() || code
  rows.value = [
    ...rows.value,
    {
      code,
      name,
      kind: 'EXTRA',
      unit: addDraft.value.unit.trim(),
      valueMin: null,
      valueMax: null,
      enabled: true,
      locked: false,
    },
  ]
  addOpen.value = false
}

function removeExtra(code: string) {
  rows.value = rows.value.filter((r) => !(r.kind === 'EXTRA' && r.code === code))
}

function buildPayload(): SaveVitalSignItemPayload[] {
  return rows.value.map((r, i) => ({
    code: r.code,
    name: r.name.trim() || r.code,
    kind: r.kind,
    unit: r.unit.trim() || null,
    valueMin: r.valueMin,
    valueMax: r.valueMax,
    sortOrder: (i + 1) * 10,
    enabled: r.enabled ? 1 : 0,
  }))
}

async function onSave() {
  const seen = new Set<string>()
  for (const r of rows.value) {
    if (!CODE_RE.test(r.code)) {
      message.warning('写入码：小写字母开头，字母数字下划线，最长 32')
      return
    }
    if (r.kind === 'EXTRA' && RESERVED_CODES.has(r.code)) {
      message.warning(`写入码「${r.code}」为系统保留码`)
      return
    }
    if (seen.has(r.code)) {
      message.warning(`写入码「${r.code}」重复`)
      return
    }
    seen.add(r.code)
    if (!r.name.trim()) {
      message.warning(`请填写「${r.code}」的名称`)
      return
    }
    if (r.valueMin != null && r.valueMax != null && r.valueMin > r.valueMax) {
      message.warning(`「${r.name}」最小值不能大于最大值`)
      return
    }
  }
  if (!chartRows.value.some((r) => r.enabled) && !extraRows.value.some((r) => r.enabled)) {
    message.warning('请至少启用一项体征')
    return
  }
  saving.value = true
  try {
    const list = await saveVitalSignItemConfigs(buildPayload())
    rows.value = fromServer(list)
    savedJson.value = JSON.stringify(rows.value)
    message.success('已保存')
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}

function makeColumns(kind: 'CHART' | 'EXTRA'): DataTableColumns<DraftRow> {
  const cols: DataTableColumns<DraftRow> = [
    {
      title: '写入码',
      key: 'code',
      width: 100,
      render: (row) =>
        h(NInput, {
          value: row.code,
          size: 'small',
          disabled: row.locked,
          onUpdateValue: (v: string) => {
            if (!row.locked) row.code = v.trim().toLowerCase()
          },
        }),
    },
    {
      title: '名称',
      key: 'name',
      width: 120,
      render: (row) =>
        h(NInput, {
          value: row.name,
          size: 'small',
          onUpdateValue: (v: string) => {
            row.name = v
          },
        }),
    },
    {
      title: '单位',
      key: 'unit',
      width: 88,
      render: (row) =>
        h(NInput, {
          value: row.unit,
          size: 'small',
          placeholder: '—',
          onUpdateValue: (v: string) => {
            row.unit = v
          },
        }),
    },
    {
      title: '最小',
      key: 'valueMin',
      width: 100,
      render: (row) =>
        h(NInputNumber, {
          value: row.valueMin,
          size: 'small',
          clearable: true,
          placeholder: '不校',
          onUpdateValue: (v: number | null) => {
            row.valueMin = v
          },
        }),
    },
    {
      title: '最大',
      key: 'valueMax',
      width: 100,
      render: (row) =>
        h(NInputNumber, {
          value: row.valueMax,
          size: 'small',
          clearable: true,
          placeholder: '不校',
          onUpdateValue: (v: number | null) => {
            row.valueMax = v
          },
        }),
    },
    {
      title: '启用',
      key: 'enabled',
      width: 64,
      render: (row) =>
        h(NSwitch, {
          value: row.enabled,
          onUpdateValue: (v: boolean) => {
            row.enabled = v
          },
        }),
    },
  ]
  if (kind === 'EXTRA') {
    cols.push({
      title: '',
      key: 'actions',
      width: 72,
      render: (row) =>
        h(ConfirmDeleteButton, {
          size: 'tiny',
          content: `移除扩充项「${row.name || row.code}」？`,
          onConfirm: () => removeExtra(row.code),
        }),
    })
  }
  return cols
}

const chartColumns = computed(() => makeColumns('CHART'))
const extraColumns = computed(() => makeColumns('EXTRA'))

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="page">
    <NCard size="small" :bordered="false" class="card">
      <template #header>
        <NSpace align="center" justify="space-between" style="width: 100%">
          <div>
            <div class="title">体温单体征项</div>
            <NText depth="3" class="hint">
              图内项固定六项（可停用与配上下限）；扩充项只录表、不进体温单图。空上下限表示不校验。
            </NText>
          </div>
          <NSpace>
            <NButton :disabled="loading" @click="load">刷新</NButton>
            <NButton type="primary" :disabled="!dirty || loading" :loading="saving" @click="onSave">
              保存
            </NButton>
          </NSpace>
        </NSpace>
      </template>

      <div class="section-title">图内项（CHART）</div>
      <NDataTable
        :columns="chartColumns"
        :data="chartRows"
        :loading="loading"
        size="small"
        :bordered="false"
        :single-line="false"
      />

      <NSpace align="center" justify="space-between" class="section-head">
        <div class="section-title">扩充项（EXTRA，不进图）</div>
        <NButton size="small" @click="openAdd">新增扩充项</NButton>
      </NSpace>
      <NDataTable
        :columns="extraColumns"
        :data="extraRows"
        :loading="loading"
        size="small"
        :bordered="false"
        :single-line="false"
      />
    </NCard>

    <NModal v-model:show="addOpen" preset="card" title="新增扩充项" style="width: 420px">
      <NSpace vertical>
        <NInput v-model:value="addDraft.code" placeholder="写入码，如 spo2" />
        <NInput v-model:value="addDraft.name" placeholder="名称" />
        <NInput v-model:value="addDraft.unit" placeholder="单位（可选）" />
        <NSpace justify="end">
          <NButton @click="addOpen = false">取消</NButton>
          <NButton type="primary" @click="confirmAdd">添加</NButton>
        </NSpace>
      </NSpace>
    </NModal>
  </div>
</template>

<style scoped>
.page {
  padding: 12px 16px 24px;
}
.card {
  background: var(--n-color);
}
.title {
  font-weight: 600;
  font-size: 16px;
}
.hint {
  font-size: 12px;
}
.section-title {
  margin: 12px 0 8px;
  font-weight: 600;
}
.section-head {
  margin-top: 8px;
}
</style>
