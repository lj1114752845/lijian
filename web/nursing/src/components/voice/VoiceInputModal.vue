<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import {
  NButton,
  NIcon,
  NInput,
  NModal,
  NScrollbar,
  NSpace,
  NSpin,
  NTag,
  useMessage,
} from 'naive-ui'
import { MicOutline, StopCircleOutline } from '@vicons/ionicons5'
import { ApiError } from '../../api/http'
import { transcribeAsr } from '../../api/asr'
import { useWavRecorder } from '../../composables/useWavRecorder'
import {
  buildVoiceReviewRows,
  toAsrFieldRequests,
} from './sheetVoiceFields'
import type {
  SheetVoiceField,
  SheetVoicePhase,
  SheetVoiceReviewRow,
} from './sheetVoiceFields'

const show = defineModel<boolean>('show', { default: false })

const props = withDefaults(
  defineProps<{
    fields: SheetVoiceField[]
    currentValues?: Record<string, string>
    rowLabel?: string
    maxDurationMs?: number
    applying?: boolean
  }>(),
  {
    currentValues: () => ({}),
    rowLabel: '',
    maxDurationMs: 60_000,
    applying: false,
  },
)

/** confirm 只负责返回结果；调用方回填成功后关闭弹窗，失败时保留核对内容。 */
const emit = defineEmits<{
  confirm: [rows: SheetVoiceReviewRow[]]
  cancel: []
}>()

const message = useMessage()
const phase = ref<SheetVoicePhase>('ready')
const rows = ref<SheetVoiceReviewRow[]>([])
const rawText = ref('')
const missing = ref<string[]>([])
const outOfRange = ref<string[]>([])
const stopping = ref(false)
const starting = ref(false)
let sessionFields: SheetVoiceField[] = []
let requestSeq = 0

const recorder = useWavRecorder({
  maxDurationMs: props.maxDurationMs,
  minDurationMs: 600,
  onMaxDuration: () => {
    void stopAndSubmit()
  },
})

const title = computed(() => (props.rowLabel ? `语音录入 · ${props.rowLabel}` : '语音录入'))
const elapsedText = computed(() => formatDuration(recorder.elapsedMs.value))
const maxText = computed(() => formatDuration(props.maxDurationMs))
const progressPercent = computed(() => {
  if (!props.maxDurationMs) return 0
  return Math.min(100, Math.max(0, (recorder.elapsedMs.value / props.maxDurationMs) * 100))
})
const hasAnyValue = computed(() => rows.value.some((row) => row.value.trim() !== ''))
const numberRows = computed(() => rows.value.filter((row) => row.type === 'number'))
const textRows = computed(() => rows.value.filter((row) => row.type === 'text'))

function formatDuration(ms: number): string {
  const total = Math.max(0, Math.round(ms / 1000))
  const minutes = Math.floor(total / 60)
  const seconds = total % 60
  return `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
}

function resetState() {
  phase.value = 'ready'
  rows.value = []
  rawText.value = ''
  missing.value = []
  outOfRange.value = []
  stopping.value = false
  starting.value = false
  sessionFields = []
}

function closeSession() {
  requestSeq += 1
  recorder.cancel()
  resetState()
}

function abort() {
  requestSeq += 1
  recorder.cancel()
  show.value = false
  emit('cancel')
}

async function openSession() {
  requestSeq += 1
  resetState()
  sessionFields = props.fields.slice()
  if (!sessionFields.length) {
    message.warning('当前没有可语音录入的项')
    abort()
    return
  }
  if (!recorder.supported.value) {
    message.warning('当前访问方式不支持录音，请使用 HTTPS 或 localhost')
    abort()
    return
  }
  rows.value = sessionFields.map((field) => ({
    ...field,
    value: props.currentValues[field.code] ?? '',
    missing: false,
    outOfRange: false,
  }))
}

async function startRecording() {
  if (phase.value !== 'ready' || starting.value || !sessionFields.length) return
  starting.value = true
  try {
    await recorder.start()
    if (!show.value) {
      recorder.cancel()
      return
    }
    phase.value = 'recording'
  } catch (error) {
    message.error(errorMessage(error))
  } finally {
    starting.value = false
  }
}

async function stopAndSubmit() {
  if (phase.value !== 'recording' || stopping.value || !sessionFields.length) return
  stopping.value = true
  const seq = ++requestSeq
  try {
    const blob = await recorder.stop()
    if (seq !== requestSeq) return
    if (!blob) {
      message.warning('录音太短，请重新录制')
      phase.value = 'ready'
      return
    }
    phase.value = 'uploading'
    const result = await transcribeAsr(toAsrFieldRequests(sessionFields), blob)
    if (seq !== requestSeq) return
    const previous = new Map(rows.value.map((row) => [row.code, row.value] as const))
    const next = buildVoiceReviewRows(sessionFields, result, previous)
    const text = result.text.trim()
    rawText.value = text ? [rawText.value.trim(), text].filter(Boolean).join('\n') : rawText.value
    rows.value = next
    missing.value = next.filter((row) => row.missing).map((row) => row.caption)
    outOfRange.value = next.filter((row) => row.outOfRange).map((row) => row.caption)
    phase.value = 'review'
  } catch (error) {
    if (seq !== requestSeq) return
    message.error(errorMessage(error))
    phase.value = 'ready'
  } finally {
    stopping.value = false
  }
}

function confirm() {
  if (props.applying) return
  const values = rows.value
    .map((item) => ({ ...item, value: item.value.trim() }))
    .filter((item) => item.value !== '')
  if (!values.length) {
    message.warning('请至少填写一项')
    return
  }
  emit('confirm', values)
}

/** 保留已识别/已改的值，再录一轮；新结果只覆盖本轮识别到的项。 */
async function reRecord() {
  if (phase.value !== 'review' || starting.value || props.applying) return
  missing.value = []
  outOfRange.value = []
  phase.value = 'ready'
  await startRecording()
}

watch(show, (open) => {
  if (open) void openSession()
  else closeSession()
})

onUnmounted(() => {
  requestSeq += 1
  recorder.cancel()
})

function errorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.status === 503) return '语音识别未配置，请联系管理员'
    if (error.status === 429) return '语音识别繁忙，请稍后重试'
    return error.message || '语音识别失败'
  }
  if (error instanceof DOMException) {
    if (error.name === 'NotAllowedError') return '麦克风权限被拒绝，请在浏览器设置中允许'
    if (error.name === 'NotFoundError') return '未找到可用的麦克风'
    if (error.name === 'NotReadableError') return '麦克风被其他程序占用'
    if (error.name === 'SecurityError') return '当前访问方式不允许录音，请使用 HTTPS 或 localhost'
  }
  return error instanceof Error ? error.message : '语音识别失败'
}
</script>

<template>
  <NModal
    v-model:show="show"
    preset="card"
    class="voice-modal"
    :title="title"
    style="width: min(92vw, 720px); max-height: 84vh"
    :bordered="false"
    :segmented="{ content: true }"
    :content-style="{ padding: '16px' }"
    display-directive="if"
    :mask-closable="false"
    :close-on-esc="false"
    :closable="false"
  >
    <NScrollbar class="voice-body" style="max-height: min(52vh, 460px)">
      <div v-if="phase === 'ready'" class="voice-ready">
        <div class="voice-ready-hero">
          <button
            type="button"
            class="voice-ready-mark"
            :disabled="starting"
            aria-label="开始录音"
            @click="startRecording"
          >
            <NIcon :component="MicOutline" />
          </button>
          <div class="voice-ready-title">点击开始录音</div>
          <div class="voice-tip">
            请说出指标和数值，例如：体温37.2，脉搏80，疼痛8分。最长 {{ maxText }}。
          </div>
        </div>

        <div class="voice-section-head">
          <span>可语音录入项</span>
          <span class="voice-section-count">{{ rows.length }} 项</span>
        </div>
        <div class="voice-fields">
          <div v-for="row in rows" :key="row.code" class="voice-field">
            <div class="voice-field-main">
              <div class="voice-field-caption">{{ row.caption }}</div>
              <div class="voice-field-meta">
                <span>关键词：{{ row.key }}</span>
                <span v-if="row.value">当前：{{ row.value }}</span>
              </div>
            </div>
            <NTag size="tiny" :type="row.type === 'number' ? 'info' : 'default'">
              {{ row.type === 'number' ? '数字' : '文本' }}
            </NTag>
          </div>
        </div>
        <div class="voice-tip voice-tip-left">
          数字项自动抽数值，文本项自动带入关键词后的内容；确认前均可修改。
        </div>
      </div>

      <div v-else-if="phase === 'recording'" class="voice-record">
        <div class="voice-record-head">
          <div class="voice-pulse">
            <NIcon :component="MicOutline" />
          </div>
          <div class="voice-record-main">
            <div class="voice-record-status">
              <span class="voice-timer">{{ elapsedText }}</span>
              <span class="voice-record-label">录音中</span>
            </div>
            <div class="voice-tip voice-tip-left">
              请说出指标和数值，例如：体温37.2，脉搏80，疼痛8分。最长 {{ maxText }}。
            </div>
          </div>
        </div>

        <div class="voice-progress">
          <span :style="{ width: `${progressPercent}%` }" />
        </div>

        <div class="voice-section-head">
          <span>可语音录入项</span>
          <span class="voice-section-count">{{ rows.length }} 项</span>
        </div>
        <div class="voice-fields">
          <div v-for="row in rows" :key="row.code" class="voice-field">
            <div class="voice-field-main">
              <div class="voice-field-caption">{{ row.caption }}</div>
              <div class="voice-field-meta">
                <span>关键词：{{ row.key }}</span>
                <span v-if="row.value">当前：{{ row.value }}</span>
              </div>
            </div>
            <NTag size="tiny" :type="row.type === 'number' ? 'info' : 'default'">
              {{ row.type === 'number' ? '数字' : '文本' }}
            </NTag>
          </div>
        </div>
        <div class="voice-tip voice-tip-left">
          数字项自动抽数值，文本项自动带入关键词后的内容；确认前均可修改。
        </div>
      </div>

      <div v-else-if="phase === 'uploading'" class="voice-uploading">
        <NSpin size="large" />
        <div class="voice-tip">正在识别…</div>
      </div>

      <div v-else class="voice-review">
        <div v-if="missing.length || outOfRange.length" class="voice-alerts">
          <NTag v-if="missing.length" type="warning" size="small">
            未识别：{{ missing.join('、') }}
          </NTag>
          <NTag v-if="outOfRange.length" type="error" size="small">
            超出范围：{{ outOfRange.join('、') }}
          </NTag>
        </div>

        <div class="voice-raw">
          <div class="voice-raw-label">识别原文</div>
          <NInput
            :value="rawText"
            type="textarea"
            readonly
            :autosize="{ minRows: 2, maxRows: 4 }"
            placeholder="（空）"
          />
        </div>

        <div v-if="numberRows.length" class="voice-number-grid">
          <div v-for="row in numberRows" :key="row.code" class="voice-number-cell">
            <div class="voice-review-head">
              <span class="voice-review-label">{{ row.caption }}</span>
              <NTag v-if="row.missing" size="small" type="warning">未识别</NTag>
              <NTag v-if="row.outOfRange" size="small" type="error">超出范围</NTag>
            </div>
            <NInput
              v-model:value="row.value"
              size="small"
              :input-props="{ inputmode: 'decimal' }"
              placeholder="未识别，可手动填写"
              clearable
            />
          </div>
        </div>

        <div v-if="textRows.length" class="voice-text-list">
          <div v-for="row in textRows" :key="row.code" class="voice-text-row">
            <div class="voice-review-head">
              <span class="voice-review-label">{{ row.caption }}</span>
              <NTag v-if="row.missing" size="small" type="warning">未识别</NTag>
              <NTag v-if="row.outOfRange" size="small" type="error">超出范围</NTag>
            </div>
            <NInput
              v-model:value="row.value"
              type="textarea"
              :autosize="{ minRows: 1, maxRows: 4 }"
              placeholder="未识别，可手动填写"
            />
          </div>
        </div>

        <div class="voice-tip">可继续录音补充未识别项，已有值会保留；确认后只回填非空项。</div>
      </div>
    </NScrollbar>

    <template #footer>
      <NSpace justify="end">
        <NButton
          v-if="phase === 'ready'"
          type="primary"
          :loading="starting"
          @click="startRecording"
        >
          <template #icon>
            <NIcon :component="MicOutline" />
          </template>
          开始录音
        </NButton>
        <NButton
          v-else-if="phase === 'recording'"
          type="primary"
          :loading="stopping"
          @click="stopAndSubmit"
        >
          <template #icon>
            <NIcon :component="StopCircleOutline" />
          </template>
          停止并识别
        </NButton>
        <template v-else-if="phase === 'review'">
          <NButton :disabled="applying || starting" @click="reRecord">
            <template #icon>
              <NIcon :component="MicOutline" />
            </template>
            继续录音
          </NButton>
          <NButton
            type="primary"
            :loading="applying"
            :disabled="!hasAnyValue || applying"
            @click="confirm"
          >
            确认回填
          </NButton>
        </template>
        <NButton :disabled="applying" @click="abort">取消</NButton>
      </NSpace>
    </template>
  </NModal>
</template>

<style scoped>
.voice-ready {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.voice-ready-hero {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 4px 0 2px;
}

.voice-ready-mark {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 64px;
  height: 64px;
  padding: 0;
  border: 0;
  border-radius: 50%;
  background: rgba(var(--color-primary-rgb), 0.12);
  box-shadow: 0 0 0 6px rgba(var(--color-primary-rgb), 0.06);
  color: var(--color-primary);
  font-size: 28px;
  cursor: pointer;
  transition: transform 0.15s ease, box-shadow 0.15s ease;
}

.voice-ready-mark:hover:not(:disabled) {
  transform: scale(1.04);
  box-shadow: 0 0 0 8px rgba(var(--color-primary-rgb), 0.08);
}

.voice-ready-mark:disabled {
  opacity: 0.6;
  cursor: wait;
}

.voice-ready-title {
  color: var(--color-text);
  font-size: 15px;
  font-weight: 600;
}

.voice-record {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.voice-record-head {
  display: flex;
  align-items: center;
  gap: 12px;
}

.voice-record-main {
  display: flex;
  flex: 1;
  min-width: 0;
  flex-direction: column;
  gap: 4px;
}

.voice-record-status {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.voice-record-label {
  color: var(--color-primary);
  font-size: 13px;
  font-weight: 600;
}

.voice-pulse {
  position: relative;
  display: flex;
  flex-shrink: 0;
  align-items: center;
  justify-content: center;
  width: 52px;
  height: 52px;
  margin: 4px 10px 4px 4px;
  border-radius: 50%;
  background: rgba(var(--color-primary-rgb), 0.12);
  color: var(--color-primary);
  font-size: 24px;
}

.voice-pulse::before,
.voice-pulse::after {
  content: '';
  position: absolute;
  inset: 0;
  border-radius: 50%;
  border: 2px solid var(--color-primary);
  opacity: 0;
  animation: voice-ping 1.8s ease-out infinite;
}

.voice-pulse::after {
  animation-delay: 0.9s;
}

@keyframes voice-ping {
  0% {
    transform: scale(0.82);
    opacity: 0.55;
  }
  100% {
    transform: scale(1.22);
    opacity: 0;
  }
}

.voice-timer {
  font-size: 24px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  color: var(--color-text);
}

.voice-progress {
  width: 100%;
  height: 6px;
  border-radius: 999px;
  background: var(--color-border);
  overflow: hidden;
}

.voice-progress span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--color-primary);
  transition: width 0.1s linear;
}

.voice-tip {
  color: var(--color-text-muted);
  font-size: 13px;
  line-height: 1.6;
  text-align: center;
}

.voice-tip-left {
  text-align: left;
}

.voice-section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 4px;
  color: var(--color-text);
  font-size: 13px;
  font-weight: 600;
}

.voice-section-count {
  color: var(--color-text-muted);
  font-weight: 400;
}

.voice-fields {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
  gap: 8px;
}

.voice-field {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 8px 10px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
}

.voice-field-main {
  flex: 1;
  min-width: 0;
}

.voice-field-caption {
  color: var(--color-text);
  font-weight: 500;
  line-height: 1.5;
  word-break: break-word;
}

.voice-field-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 12px;
  margin-top: 2px;
  color: var(--color-text-muted);
  font-size: 12px;
  overflow-wrap: anywhere;
}

.voice-uploading {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 16px;
  padding: 32px 0;
}

.voice-review {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.voice-alerts {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.voice-raw {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.voice-raw-label {
  color: var(--color-text-muted);
  font-size: 12px;
}

.voice-number-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(190px, 1fr));
  gap: 8px;
}

.voice-number-cell,
.voice-text-row {
  padding: 8px 10px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
}

.voice-text-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.voice-review-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 6px;
}

.voice-review-label {
  color: var(--color-text);
  font-size: 13px;
  font-weight: 600;
  line-height: 1.4;
  word-break: break-word;
}
</style>
