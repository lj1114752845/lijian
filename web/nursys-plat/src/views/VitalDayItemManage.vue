<script setup lang="ts">
/**
 * 体温单日项目配置：code 落库；chartKey 底栏槽；mapping 可选保留（IO 主路径 EXTRACT.IO_LINE）。
 */
import { computed, h, onMounted, ref } from 'vue'
import {
  NButton,
  NCard,
  NDataTable,
  NInput,
  NInputNumber,
  NModal,
  NSelect,
  NSpace,
  NSwitch,
  NText,
  useMessage,
} from 'naive-ui'
import type { DataTableColumns, SelectOption } from 'naive-ui'
import {
  listVitalDayItemConfigs,
  saveVitalDayItemConfigs,
  type SaveVitalDayItemPayload,
  type VitalDayItemConfig,
} from '../api/vitalDayItems'
import { ApiError } from '../api/http'
import ConfirmDeleteButton from '../components/ConfirmDeleteButton.vue'
import { useDirtyLeaveGuard } from '../composables/useDirtyLeaveGuard'

const CODE_RE = /^[a-z][a-z0-9_]{0,31}$/

const CHART_KEY_OPTIONS: SelectOption[] = [
  { label: '无（不进标准底栏）', value: '' },
  { label: '总入量', value: 'intake' },
  { label: '总出量', value: 'output' },
  { label: '尿量', value: 'urine' },
  { label: '大便', value: 'stool' },
  { label: '引流', value: 'drainage' },
  { label: '身高', value: 'height' },
  { label: '体重', value: 'weight' },
  { label: '过敏', value: 'allergy' },
]

const widgetOptions: SelectOption[] = [
  { label: '数值', value: 'NUMBER' },
  { label: '文本', value: 'TEXT' },
  { label: '可输可选', value: 'SUGGEST' },
]

const sourceOptions: SelectOption[] = [
  { label: '手填', value: 'HAND' },
  { label: '出入量文书', value: 'IO_SHEET' },
  { label: '过敏史', value: 'ALLERGY' },
]

const spanOptions: SelectOption[] = [
  { label: '半行', value: 'HALF' },
  { label: '整行', value: 'FULL' },
]

type DraftRow = {
  code: string
  name: string
  widget: string
  source: string
  chartKey: string
  mapping: string
  unit: string
  valueMin: number | null
  valueMax: number | null
  span: string
  enabled: boolean
  suggestOptionsText: string
}

const message = useMessage()
const loading = ref(false)
const saving = ref(false)
const rows = ref<DraftRow[]>([])
const savedJson = ref(JSON.stringify(rows.value))
const addOpen = ref(false)
const addDraft = ref({
  code: '',
  name: '',
  widget: 'NUMBER',
  source: 'HAND',
  chartKey: '',
  mapping: '',
})

const dirty = computed(() => JSON.stringify(rows.value) !== savedJson.value)
useDirtyLeaveGuard(dirty)

function toDraft(c: VitalDayItemConfig): DraftRow {
  return {
    code: c.code.toLowerCase(),
    name: c.name,
    widget: String(c.widget || 'NUMBER').toUpperCase(),
    source: String(c.source || 'HAND').toUpperCase(),
    chartKey: (c.chartKey ?? '').toLowerCase(),
    mapping: (c.mapping ?? '').toLowerCase(),
    unit: c.unit ?? '',
    valueMin: c.valueMin ?? null,
    valueMax: c.valueMax ?? null,
    span: String(c.span || 'HALF').toUpperCase(),
    enabled: c.enabled !== 0,
    suggestOptionsText: (c.suggestOptions ?? []).join('\n'),
  }
}

function fromServer(list: VitalDayItemConfig[]): DraftRow[] {
  return [...list]
    .sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0) || a.code.localeCompare(b.code))
    .map(toDraft)
}

async function load() {
  loading.value = true
  try {
    const list = await listVitalDayItemConfigs()
    rows.value = fromServer(list)
    savedJson.value = JSON.stringify(rows.value)
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '加载日项目配置失败')
  } finally {
    loading.value = false
  }
}

function move(index: number, delta: number) {
  const next = index + delta
  if (next < 0 || next >= rows.value.length) return
  const copy = [...rows.value]
  const [item] = copy.splice(index, 1)
  copy.splice(next, 0, item)
  rows.value = copy
}

function removeRow(index: number) {
  if (rows.value.length <= 1) {
    message.warning('至少保留一条日项目')
    return
  }
  rows.value = rows.value.filter((_, i) => i !== index)
}

function openAdd() {
  addDraft.value = { code: '', name: '', widget: 'NUMBER', source: 'HAND', chartKey: '', mapping: '' }
  addOpen.value = true
}

function confirmAdd() {
  const code = addDraft.value.code.trim().toLowerCase()
  if (!CODE_RE.test(code)) {
    message.warning('写入码：小写字母开头，字母数字下划线，最长 32')
    return
  }
  if (rows.value.some((r) => r.code === code)) {
    message.warning('写入码已存在')
    return
  }
  const name = addDraft.value.name.trim() || code
  const chartKey = addDraft.value.chartKey.trim().toLowerCase()
  if (chartKey && rows.value.some((r) => r.chartKey === chartKey)) {
    message.warning(`底栏显示「${chartKey}」已被占用`)
    return
  }
  const source = addDraft.value.source
  const mapping = addDraft.value.mapping.trim().toLowerCase()
  if (source !== 'IO_SHEET' && mapping) {
    message.warning('仅出入量来源可配置 mapping（可选保留键）')
    return
  }
  rows.value = [
    ...rows.value,
    {
      code,
      name,
      widget: addDraft.value.widget,
      source,
      chartKey,
      mapping: source === 'IO_SHEET' ? mapping : '',
      unit: addDraft.value.widget === 'NUMBER' ? 'ml' : '',
      valueMin: null,
      valueMax: null,
      span: 'HALF',
      enabled: true,
      suggestOptionsText: '',
    },
  ]
  addOpen.value = false
}

function buildPayload(): SaveVitalDayItemPayload[] {
  return rows.value.map((r, i) => {
    const suggest =
      r.widget === 'SUGGEST'
        ? r.suggestOptionsText
            .split(/[\n,，]/)
            .map((s) => s.trim())
            .filter(Boolean)
        : null
    const source = r.source
    return {
      code: r.code.trim().toLowerCase(),
      name: r.name.trim() || r.code,
      widget: r.widget,
      source,
      chartKey: r.chartKey.trim() || null,
      mapping: source === 'IO_SHEET' ? r.mapping.trim() || null : null,
      unit: r.unit.trim() || null,
      valueMin: r.widget === 'NUMBER' ? r.valueMin : null,
      valueMax: r.widget === 'NUMBER' ? r.valueMax : null,
      span: r.span,
      sortOrder: (i + 1) * 10,
      enabled: r.enabled ? 1 : 0,
      suggestOptions: suggest && suggest.length ? suggest : null,
    }
  })
}

async function onSave() {
  if (rows.value.length === 0) {
    message.warning('请至少保留一条日项目')
    return
  }
  if (!rows.value.some((r) => r.enabled)) {
    message.warning('请至少启用一条日项目')
    return
  }
  const codes = new Set<string>()
  const chartKeys = new Set<string>()
  const mappings = new Set<string>()
  for (const r of rows.value) {
    const code = r.code.trim().toLowerCase()
    if (!CODE_RE.test(code)) {
      message.warning(`写入码不合法：${r.code}`)
      return
    }
    if (codes.has(code)) {
      message.warning(`写入码重复：${code}`)
      return
    }
    codes.add(code)
    const chartKey = r.chartKey.trim().toLowerCase()
    if (chartKey) {
      if (chartKeys.has(chartKey)) {
        message.warning(`底栏显示重复：${chartKey}`)
        return
      }
      chartKeys.add(chartKey)
    }
    if (r.source === 'IO_SHEET') {
      const mapping = r.mapping.trim().toLowerCase()
      if (mapping) {
        if (mappings.has(mapping)) {
          message.warning(`mapping 重复：${mapping}`)
          return
        }
        mappings.add(mapping)
      }
    } else if (r.mapping.trim()) {
      message.warning(`「${code}」非出入量来源，勿填 mapping`)
      return
    }
    if (!r.name.trim()) {
      message.warning(`请填写「${code}」的名称`)
      return
    }
    if (
      r.widget === 'NUMBER' &&
      r.valueMin != null &&
      r.valueMax != null &&
      r.valueMin > r.valueMax
    ) {
      message.warning(`「${code}」最小值不能大于最大值`)
      return
    }
  }
  saving.value = true
  try {
    const list = await saveVitalDayItemConfigs(buildPayload())
    rows.value = fromServer(list)
    savedJson.value = JSON.stringify(rows.value)
    message.success('已保存')
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}

const columns = computed<DataTableColumns<DraftRow>>(() => [
  {
    title: '顺序',
    key: 'ord',
    width: 88,
    render: (_row, index) =>
      h(NSpace, { size: 4 }, () => [
        h(NButton, { size: 'tiny', disabled: index === 0, onClick: () => move(index, -1) }, () => '↑'),
        h(
          NButton,
          { size: 'tiny', disabled: index === rows.value.length - 1, onClick: () => move(index, 1) },
          () => '↓',
        ),
      ]),
  },
  {
    title: '写入码',
    key: 'code',
    width: 110,
    render: (row) =>
      h(NInput, {
        value: row.code,
        size: 'small',
        placeholder: '如 stool',
        onUpdateValue: (v: string) => {
          row.code = v.trim().toLowerCase()
        },
      }),
  },
  {
    title: '名称',
    key: 'name',
    width: 100,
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
    title: '底栏显示',
    key: 'chartKey',
    width: 140,
    render: (row) =>
      h(NSelect, {
        value: row.chartKey,
        options: CHART_KEY_OPTIONS,
        size: 'small',
        clearable: true,
        onUpdateValue: (v: string | null) => {
          row.chartKey = (v ?? '').toLowerCase()
        },
      }),
  },
  {
    title: '文书映射',
    key: 'mapping',
    width: 170,
    render: (row) =>
      h(NInput, {
        value: row.mapping,
        size: 'small',
        placeholder: '可选保留',
        disabled: row.source !== 'IO_SHEET',
        onUpdateValue: (v: string) => {
          row.mapping = (v ?? '').toLowerCase()
        },
      }),
  },
  {
    title: '控件',
    key: 'widget',
    width: 140,
    render: (row) =>
      h(NSelect, {
        value: row.widget,
        options: widgetOptions,
        size: 'small',
        onUpdateValue: (v: string) => {
          row.widget = v
        },
      }),
  },
  {
    title: '数据源',
    key: 'source',
    width: 150,
    render: (row) =>
      h(NSelect, {
        value: row.source,
        options: sourceOptions,
        size: 'small',
        onUpdateValue: (v: string) => {
          row.source = v
          if (v !== 'IO_SHEET') row.mapping = ''
        },
      }),
  },
  {
    title: '单位',
    key: 'unit',
    width: 72,
    render: (row) =>
      h(NInput, {
        value: row.unit,
        size: 'small',
        placeholder: '—',
        disabled: row.widget !== 'NUMBER',
        onUpdateValue: (v: string) => {
          row.unit = v
        },
      }),
  },
  {
    title: '最小',
    key: 'valueMin',
    width: 96,
    render: (row) =>
      h(NInputNumber, {
        value: row.valueMin,
        size: 'small',
        clearable: true,
        placeholder: '不校',
        disabled: row.widget !== 'NUMBER',
        onUpdateValue: (v: number | null) => {
          row.valueMin = v
        },
      }),
  },
  {
    title: '最大',
    key: 'valueMax',
    width: 96,
    render: (row) =>
      h(NInputNumber, {
        value: row.valueMax,
        size: 'small',
        clearable: true,
        placeholder: '不校',
        disabled: row.widget !== 'NUMBER',
        onUpdateValue: (v: number | null) => {
          row.valueMax = v
        },
      }),
  },
  {
    title: '布局',
    key: 'span',
    width: 90,
    render: (row) =>
      h(NSelect, {
        value: row.span,
        options: spanOptions,
        size: 'small',
        onUpdateValue: (v: string) => {
          row.span = v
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
  {
    title: '可选建议',
    key: 'suggest',
    minWidth: 130,
    render: (row) =>
      h(NInput, {
        value: row.suggestOptionsText,
        type: 'textarea',
        rows: 2,
        size: 'small',
        disabled: row.widget !== 'SUGGEST',
        placeholder: row.widget === 'SUGGEST' ? '每行一项' : '仅「可输可选」可用',
        onUpdateValue: (v: string) => {
          row.suggestOptionsText = v
        },
      }),
  },
  {
    title: '',
    key: 'actions',
    width: 72,
    render: (row, index) =>
      h(ConfirmDeleteButton, {
        size: 'tiny',
        disabled: rows.value.length <= 1,
        content: `从配置中移除「${row.name || row.code}」（${row.code}）？`,
        onConfirm: () => removeRow(index),
      }),
  },
])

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
            <div class="title">体温单日项目</div>
            <NText depth="3" class="hint">
              配置体温单侧栏日项目：写入码、底栏显示、出入量映射或过敏来源等。
            </NText>
          </div>
          <NSpace>
            <NButton size="small" :disabled="loading || saving" @click="openAdd">新增</NButton>
            <NButton size="small" :disabled="loading || saving" @click="load">刷新</NButton>
            <NButton type="primary" size="small" :loading="saving" :disabled="!dirty || loading" @click="onSave">
              保存
            </NButton>
          </NSpace>
        </NSpace>
      </template>
      <NDataTable
        :columns="columns"
        :data="rows"
        :loading="loading"
        size="small"
        :bordered="false"
        :single-line="false"
        :row-key="(r: DraftRow) => r.code"
      />
    </NCard>

    <NModal v-model:show="addOpen" preset="card" title="新增日项目" style="width: min(460px, 92vw)">
      <NSpace vertical :size="12">
        <div>
          <div class="field-lab">写入码</div>
          <NInput v-model:value="addDraft.code" placeholder="小写字母开头，如 intake / db" />
        </div>
        <div>
          <div class="field-lab">名称</div>
          <NInput v-model:value="addDraft.name" placeholder="侧栏显示名" />
        </div>
        <div>
          <div class="field-lab">底栏显示（可选）</div>
          <NSelect v-model:value="addDraft.chartKey" :options="CHART_KEY_OPTIONS" clearable />
        </div>
        <div>
          <div class="field-lab">控件</div>
          <NSelect v-model:value="addDraft.widget" :options="widgetOptions" />
        </div>
        <div>
          <div class="field-lab">数据源</div>
          <NSelect
            v-model:value="addDraft.source"
            :options="sourceOptions"
            @update:value="(v: string) => { if (v !== 'IO_SHEET') addDraft.mapping = '' }"
          />
        </div>
        <div v-if="addDraft.source === 'IO_SHEET'">
          <div class="field-lab">mapping（可选）</div>
          <NInput v-model:value="addDraft.mapping" placeholder="可选保留键；拉数走 EXTRACT.IO_LINE" clearable />
        </div>
        <NSpace justify="end">
          <NButton @click="addOpen = false">取消</NButton>
          <NButton type="primary" @click="confirmAdd">加入列表</NButton>
        </NSpace>
      </NSpace>
    </NModal>
  </div>
</template>

<style scoped>
.page {
  padding: 12px 16px 24px;
  height: 100%;
  box-sizing: border-box;
}
.card {
  background: var(--n-color);
}
.title {
  font-weight: 600;
  font-size: 15px;
}
.hint {
  display: block;
  margin-top: 4px;
  font-size: 12px;
  max-width: 52rem;
}
.field-lab {
  font-size: 12px;
  margin-bottom: 4px;
  opacity: 0.75;
}
</style>
