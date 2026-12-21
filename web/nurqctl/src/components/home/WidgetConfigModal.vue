<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { NButton, NInput, NModal, NScrollbar, NSpace, NText, useMessage } from 'naive-ui'
import {
  applyDateRangeParams,
  defaultRangeValue,
  defaultToolbarParams,
  parseTableStyleConfig,
  resolveDataArgs,
  type DataPanelTableStyle,
} from '@lijian/data-panel'
import { ApiError } from '../../api/http'
import { callQcHomeProc } from '../../api/qcHomeChart'
import {
  isPanelConfig,
  widgetTypeLabel,
  type QcHomePanelConfig,
  type QcHomeToolbarControl,
  type QcHomeWidget,
  type QcHomeWidgetConfig,
} from '../../types/qcHomeLayout'
import {
  PARSE_ADVERSE_TREND,
  PARSE_QC_SUMMARY_TABLE,
  STYLE_QC_SUMMARY_TABLE,
} from './qcHomeChartSamples'

type QcHomeTableStyleConfig = DataPanelTableStyle

const props = defineProps<{
  show: boolean
  widget: QcHomeWidget | null
}>()

const emit = defineEmits<{
  'update:show': [boolean]
  save: [patch: { title: string; config: QcHomeWidgetConfig }]
}>()

const message = useMessage()

const title = ref('')
const dataSource = ref('')
const dataArgs = ref('@periodStart,@periodEnd,@wardCode')
const parseExpr = ref('')
const toolbarJson = ref('')
const toolbarError = ref('')
const styleJson = ref('')
const styleError = ref('')

const procTesting = ref(false)
const procTestArgs = ref('')
const procTestResult = ref('')
const PROC_TEST_MAX_ROWS = 200

const typeLabel = computed(() =>
  props.widget ? widgetTypeLabel(props.widget.type) : '',
)

const isTable = computed(() => props.widget?.type === 'table')

const parseHint = computed(() =>
  isTable.value
    ? '数据解析 parse（→ { columns, rows }；输入 { rows, args }）'
    : '数据解析 parse（→ ECharts option；输入 { rows, args }）',
)

function defaultsForType(type: string) {
  if (type === 'table') {
    return {
      dataSource: 'usp_qc_home_summary',
      dataArgs: '@periodStart,@periodEnd,@wardCode',
      parse: PARSE_QC_SUMMARY_TABLE,
      style: STYLE_QC_SUMMARY_TABLE as QcHomeTableStyleConfig,
    }
  }
  return {
    dataSource: 'usp_qc_home_adverse_trend',
    dataArgs: '@periodStart,@periodEnd,@wardCode',
    parse: PARSE_ADVERSE_TREND,
    style: undefined as QcHomeTableStyleConfig | undefined,
  }
}

function syncFromWidget() {
  const w = props.widget
  if (!w) return
  title.value = w.title?.trim() || widgetTypeLabel(w.type)
  const d = defaultsForType(w.type)
  dataSource.value = d.dataSource
  dataArgs.value = d.dataArgs
  parseExpr.value = d.parse
  toolbarJson.value = ''
  toolbarError.value = ''
  styleJson.value = d.style ? JSON.stringify(d.style, null, 2) : ''
  styleError.value = ''
  if (isPanelConfig(w.config)) {
    dataSource.value = w.config.dataSource
    dataArgs.value = w.config.dataArgs
    parseExpr.value = w.config.parse
    toolbarJson.value = w.config.toolbar?.length
      ? JSON.stringify(w.config.toolbar, null, 2)
      : ''
    styleJson.value =
      w.type === 'table' && w.config.style
        ? JSON.stringify(w.config.style, null, 2)
        : w.type === 'table'
          ? ''
          : styleJson.value
  }
}

watch(
  () => [props.show, props.widget?.i] as const,
  ([open]) => {
    if (open) {
      syncFromWidget()
      procTestArgs.value = ''
      procTestResult.value = ''
    }
  },
)

function parseToolbarField(): QcHomeToolbarControl[] | undefined {
  const raw = toolbarJson.value.trim()
  if (!raw) return undefined
  try {
    const parsed = JSON.parse(raw) as unknown
    if (!Array.isArray(parsed)) {
      toolbarError.value = 'toolbar 须为 JSON 数组'
      return undefined
    }
    toolbarError.value = ''
    return parsed as QcHomeToolbarControl[]
  } catch {
    toolbarError.value = 'toolbar JSON 无法解析'
    return undefined
  }
}

function parseStyleField(): QcHomeTableStyleConfig | undefined {
  const raw = styleJson.value.trim()
  if (!raw) {
    styleError.value = ''
    return undefined
  }
  try {
    const parsed = JSON.parse(raw) as unknown
    const style = parseTableStyleConfig(parsed)
    if (!style) {
      styleError.value = 'style 无法识别'
      return undefined
    }
    styleError.value = ''
    return style
  } catch {
    styleError.value = 'style JSON 无法解析'
    return undefined
  }
}

function normalizeDataArgsInput(raw: string): string {
  return raw
    .replace(/\$\{([A-Za-z_][A-Za-z0-9_]*)\}/g, '@$1')
    .replace(/@period\s*[,，]\s*@wardCode/gi, '@periodStart,@periodEnd,@wardCode')
}

function buildProcTestVars(toolbar: QcHomeToolbarControl[] | undefined): Record<string, string> {
  const vars = defaultToolbarParams(toolbar)
  const argsRaw = dataArgs.value.toLowerCase()
  if (
    (argsRaw.includes('@periodstart') || argsRaw.includes('@periodend')) &&
    (!vars.periodStart || !vars.periodEnd)
  ) {
    applyDateRangeParams(vars, 'period', defaultRangeValue(7))
  }
  if (argsRaw.includes('@wardcode') && vars.wardCode == null) {
    vars.wardCode = ''
  }
  return vars
}

async function onTestProcedure() {
  const procedure = dataSource.value.trim()
  if (!procedure) {
    message.warning('请先填写存储过程名')
    return
  }
  const toolbar = parseToolbarField()
  if (toolbarJson.value.trim() && toolbarError.value) return

  procTesting.value = true
  procTestResult.value = ''
  try {
    const argsSpec = normalizeDataArgsInput(dataArgs.value)
    const vars = buildProcTestVars(toolbar)
    const args = resolveDataArgs(argsSpec, vars)
    procTestArgs.value = JSON.stringify(args)
    const rows = await callQcHomeProc({ procedure, args })
    const clipped = rows.length > PROC_TEST_MAX_ROWS
    const slice = clipped ? rows.slice(0, PROC_TEST_MAX_ROWS) : rows
    const payload = {
      procedure,
      args,
      rowCount: rows.length,
      ...(clipped ? { truncatedTo: PROC_TEST_MAX_ROWS } : {}),
      rows: slice,
    }
    procTestResult.value = JSON.stringify(payload, null, 2)
    message.success(
      clipped
        ? `返回 ${rows.length} 行（已截断展示前 ${PROC_TEST_MAX_ROWS} 行）`
        : `返回 ${rows.length} 行`,
    )
  } catch (e) {
    const msg = e instanceof ApiError ? e.message : e instanceof Error ? e.message : '调用失败'
    procTestResult.value = ''
    message.error(msg)
  } finally {
    procTesting.value = false
  }
}

async function onCopyProcTest() {
  const text = procTestResult.value.trim()
  if (!text) {
    message.warning('暂无结果可复制')
    return
  }
  try {
    await navigator.clipboard.writeText(text)
    message.success('已复制，可粘贴给 AI 生成 parse')
  } catch {
    message.error('复制失败，请手动全选复制')
  }
}

function onPositive() {
  if (!props.widget) return
  const toolbar = parseToolbarField()
  if (toolbarJson.value.trim() && toolbarError.value) return
  const style = props.widget.type === 'table' ? parseStyleField() : undefined
  if (props.widget.type === 'table' && styleJson.value.trim() && styleError.value) return
  const config: QcHomePanelConfig = {
    dataSource: dataSource.value.trim(),
    dataArgs: normalizeDataArgsInput(dataArgs.value),
    parse: parseExpr.value,
    ...(toolbar?.length ? { toolbar } : {}),
    ...(style ? { style } : {}),
  }
  emit('save', {
    title: title.value.trim() || widgetTypeLabel(props.widget.type),
    config,
  })
  emit('update:show', false)
}
</script>

<template>
  <NModal
    :show="show"
    preset="card"
    :title="`面板配置 · ${typeLabel}`"
    style="width: min(640px, 94vw)"
    :content-style="{ overflow: 'hidden', paddingTop: '12px', paddingBottom: '8px' }"
    :mask-closable="false"
    @update:show="(v: boolean) => emit('update:show', v)"
  >
    <NScrollbar style="max-height: min(62vh, 560px)">
      <NSpace vertical :size="12" class="cfg-body">
        <div class="field">
          <NText depth="3" class="lab">标题</NText>
          <NInput v-model:value="title" size="small" placeholder="面板标题" />
        </div>
        <div class="field">
          <NText depth="3" class="lab">存储过程</NText>
          <NInput v-model:value="dataSource" size="small" placeholder="usp_…" />
        </div>
        <div class="field">
          <NText depth="3" class="lab">入参（逗号分隔；dateRange 的 key 会产出 keyStart/keyEnd）</NText>
          <NInput v-model:value="dataArgs" size="small" placeholder="@periodStart,@periodEnd,@wardCode" />
          <NSpace :size="8" style="margin-top: 4px">
            <NButton size="small" type="primary" secondary :loading="procTesting" @click="onTestProcedure">
              测试运行
            </NButton>
            <NButton size="small" quaternary :disabled="!procTestResult" @click="onCopyProcTest">
              复制结果
            </NButton>
          </NSpace>
          <NText v-if="procTestArgs" depth="3" style="font-size: 12px; word-break: break-all">
            入参 {{ procTestArgs }}
          </NText>
          <NInput
            v-if="procTestResult"
            type="textarea"
            :rows="10"
            size="small"
            readonly
            :value="procTestResult"
            class="proc-test-out"
          />
          <NText depth="3" style="font-size: 12px">
            用当前存过 + 入参试跑，结果可复制给 AI 生成 parse / 表格列配置
          </NText>
        </div>
        <div class="field">
          <NText depth="3" class="lab">标题栏工具条（JSON，可选；type=segmented|select|dateRange）</NText>
          <NInput
            v-model:value="toolbarJson"
            type="textarea"
            :rows="6"
            size="small"
            placeholder='[{"key":"period","type":"dateRange","defaultDays":7}]'
          />
          <NText v-if="toolbarError" type="error" style="font-size: 12px">{{ toolbarError }}</NText>
        </div>
        <div class="field">
          <NText depth="3" class="lab">{{ parseHint }}</NText>
          <NInput
            v-model:value="parseExpr"
            type="textarea"
            :rows="8"
            size="small"
            placeholder="输入为 { rows, args }"
          />
        </div>
        <div v-if="isTable" class="field">
          <NText depth="3" class="lab">
            表格样式 style（表头独立；正文 单元格&gt;行&gt;列）
          </NText>
          <NInput
            v-model:value="styleJson"
            type="textarea"
            :rows="10"
            size="small"
            placeholder='{"header":{...},"columns":{...},"rowRules":[...],"cellRules":[...]}'
          />
          <NText v-if="styleError" type="error" style="font-size: 12px">{{ styleError }}</NText>
        </div>
      </NSpace>
    </NScrollbar>
    <template #footer>
      <NSpace justify="end">
        <NButton @click="emit('update:show', false)">取消</NButton>
        <NButton type="primary" @click="onPositive">确定</NButton>
      </NSpace>
    </template>
  </NModal>
</template>

<style scoped>
.cfg-body {
  padding-right: 8px;
  box-sizing: border-box;
}
.field {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.lab {
  font-size: 12px;
}
.proc-test-out :deep(textarea) {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  line-height: 1.35;
}
</style>
