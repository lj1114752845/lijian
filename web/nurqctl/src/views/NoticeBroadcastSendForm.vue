<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import {
  NButton,
  NCheckbox,
  NInput,
  NModal,
  NRadioButton,
  NRadioGroup,
  NSelect,
  NSpace,
  useMessage,
} from 'naive-ui'
import {
  broadcast,
  previewRecipients,
  type NoticeBroadcastReq,
  type NoticeLevel,
  type NoticeScope,
  type NoticeWard,
} from '../api/notices'
import { ApiError } from '../api/http'

/**
 * 质控发通知 · 发送表单（NoticeBroadcastView 子组件）。
 * 与护理端 NoticeCenterSendForm 同一布局：标签左列 + 控件右列，「发送」固定在底部操作栏。
 * 可任选一个病区（数据范围内）或全院群发；发送前先预览收件人数做二次确认。
 */
const props = defineProps<{
  /** 可全院群发（后端已按权限 + dataScope 判定） */
  all: boolean
  /** 可选病区（数据范围内） */
  wards: NoticeWard[]
}>()

const emit = defineEmits<{ sent: [] }>()

const message = useMessage()

const level = ref<NoticeLevel>('NORMAL')
const scope = ref<NoticeScope>('WARD')
const wardCode = ref<string | null>(null)
const title = ref('')
const content = ref('')
/** 是否同时发往病区大屏；默认不发 */
const screenEnabled = ref(false)
const confirming = ref(false)
const confirmShow = ref(false)
const confirmCount = ref(0)
const sending = ref(false)

const wardOptions = computed(() =>
  props.wards.map((w) => ({ label: `${w.name}（${w.code}）`, value: w.code })),
)

const scopeOptions = computed(() => {
  const opts: { label: string; value: NoticeScope }[] = [{ label: '指定病区', value: 'WARD' }]
  if (props.all) opts.push({ label: '全院', value: 'ALL' })
  return opts
})

// 数据范围内只有一个病区时默认选中，省一次点击
watch(
  () => props.wards,
  (w) => {
    if (w.length === 1 && !wardCode.value) wardCode.value = w[0].code
  },
  { immediate: true },
)

// 没有全院权限时不允许停在「全院」
watch(
  () => props.all,
  (all) => {
    if (!all && scope.value === 'ALL') scope.value = 'WARD'
  },
  { immediate: true },
)

// 大屏只对重要通知开放；切回普通时清掉勾选，避免把标记带进请求
watch(level, (v) => {
  if (v !== 'IMPORTANT') screenEnabled.value = false
})

const levelHint = computed(() =>
  level.value === 'IMPORTANT'
    ? '护士 PC / App 强制弹窗，必须点「我知道了」才消失；未确认时重连、重登继续弹。'
    : '进入通知栏显示未读红点，点开即已读。',
)

const canSubmit = computed(() => {
  if (!title.value.trim()) return false
  if (scope.value === 'WARD' && !wardCode.value) return false
  return true
})

function buildReq(): NoticeBroadcastReq {
  return {
    title: title.value.trim(),
    content: content.value.trim() || null,
    level: level.value,
    scope: scope.value,
    wardCode: scope.value === 'ALL' ? null : wardCode.value,
    screenEnabled: level.value === 'IMPORTANT' ? screenEnabled.value : false,
  }
}

/** 点「发送」：先取收件人数做二次确认（防误发全院），确认后才真正发。 */
async function onSendClick() {
  if (!canSubmit.value || confirming.value) return
  confirming.value = true
  try {
    const r = await previewRecipients(buildReq())
    if (r.recipients === 0) {
      message.warning('当前范围内没有收件人，请检查范围/病区')
      return
    }
    confirmCount.value = r.recipients
    confirmShow.value = true
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '获取收件人数失败')
  } finally {
    confirming.value = false
  }
}

async function onSend() {
  if (!canSubmit.value || sending.value) return
  sending.value = true
  try {
    const r = await broadcast(buildReq())
    message.success(`已发送给 ${r.recipients} 人`)
    title.value = ''
    content.value = ''
    screenEnabled.value = false
    confirmShow.value = false
    emit('sent')
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '发送失败')
  } finally {
    sending.value = false
  }
}
</script>

<template>
  <div class="send-form">
    <div class="form-body">
      <div class="field">
        <label class="field-label"><i class="req">*</i>级别</label>
        <div class="field-control">
          <NRadioGroup v-model:value="level" name="notice-level">
            <NRadioButton value="NORMAL">普通</NRadioButton>
            <NRadioButton value="IMPORTANT">重要</NRadioButton>
          </NRadioGroup>
          <p class="field-hint">{{ levelHint }}</p>
        </div>
      </div>

      <div class="field">
        <label class="field-label"><i class="req">*</i>范围</label>
        <div class="field-control">
          <NSelect v-model:value="scope" :options="scopeOptions" class="control-md" />
          <p v-if="scope === 'ALL'" class="field-hint field-hint--warn">全院群发，请确认内容无误。</p>
        </div>
      </div>

      <div v-if="scope === 'WARD'" class="field">
        <label class="field-label"><i class="req">*</i>病区</label>
        <div class="field-control">
          <NSelect
            v-model:value="wardCode"
            :options="wardOptions"
            placeholder="选择病区（限数据范围内）"
            filterable
            class="control-md"
          />
        </div>
      </div>

      <div v-if="level === 'IMPORTANT'" class="field">
        <label class="field-label">大屏</label>
        <div class="field-control">
          <NCheckbox v-model:checked="screenEnabled">同时发往大屏</NCheckbox>
          <p class="field-hint">不勾选时仅护士 PC / App 收件，大屏不展示。</p>
        </div>
      </div>

      <div class="field">
        <label class="field-label"><i class="req">*</i>标题</label>
        <div class="field-control">
          <NInput
            v-model:value="title"
            maxlength="200"
            show-count
            placeholder="一句话说明事项，≤200 字"
            class="control-lg"
          />
        </div>
      </div>

      <div class="field field--top">
        <label class="field-label"><i class="req req--blank">*</i>正文</label>
        <div class="field-control">
          <NInput
            v-model:value="content"
            type="textarea"
            :rows="6"
            maxlength="1000"
            show-count
            placeholder="选填：时间、地点、注意事项等，≤1000 字"
            class="control-lg"
          />
        </div>
      </div>
    </div>

    <div class="form-footer">
      <p class="footer-tip">
        重要消息会在护士 PC / App 强制弹窗，必须点「我知道了」才消失；普通消息只进通知栏。
      </p>
      <NButton type="primary" :loading="confirming || sending" :disabled="!canSubmit" @click="onSendClick">
        发送
      </NButton>
    </div>

    <NModal
      v-model:show="confirmShow"
      preset="card"
      title="确认发送"
      style="width: 420px"
      :mask-closable="false"
    >
      <p class="confirm-line">
        将发送给 <b>{{ confirmCount }}</b> 人
        <span v-if="scope === 'ALL'" class="hint-warn">（全院群发）</span>
      </p>
      <p class="confirm-sub">{{ levelHint }}</p>
      <p v-if="level === 'IMPORTANT'" class="confirm-sub">
        {{ screenEnabled ? '将同时发往病区大屏。' : '仅发护士端，不发大屏。' }}
      </p>
      <template #footer>
        <NSpace justify="end">
          <NButton :disabled="sending" @click="confirmShow = false">再看看</NButton>
          <NButton type="primary" :loading="sending" @click="onSend">确认发送</NButton>
        </NSpace>
      </template>
    </NModal>
  </div>
</template>

<style scoped>
/* 整个表单可滚动；操作栏紧跟最后一个字段（不钉在内容区底部），矮屏时吸底不被遮住 */
.send-form {
  flex: 1;
  min-height: 0;
  overflow: auto;
  display: flex;
  flex-direction: column;
}

.form-body {
  flex-shrink: 0;
  max-width: 780px;
  display: flex;
  flex-direction: column;
  gap: 18px;
  padding: 4px 8px 4px 0;
}

/* 标签左列 + 控件右列；标签右对齐，与 34px 高控件基线对齐 */
.field {
  display: grid;
  grid-template-columns: 72px minmax(0, 1fr);
  column-gap: 16px;
  align-items: start;
}

.field--top .field-label {
  padding-top: 6px;
}

.field-label {
  box-sizing: border-box;
  height: 34px;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  color: var(--color-text-secondary);
  font-size: 13px;
}

.field-control {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.control-md {
  max-width: 320px;
}

.control-lg {
  max-width: 600px;
}

.field-hint {
  margin: 0;
  color: var(--color-text-muted);
  font-size: 12px;
  line-height: 1.5;
}

.field-hint--warn {
  color: var(--color-error);
}

/* 必填星号：固定宽度便于对齐；非必填用 req--blank 占位 */
.req {
  display: inline-block;
  width: 10px;
  color: var(--color-error);
  font-style: normal;
  font-weight: 600;
}

.req--blank {
  visibility: hidden;
}

.form-footer {
  position: sticky;
  bottom: 0;
  flex-shrink: 0;
  max-width: 780px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-top: 10px;
  padding: 12px 8px 4px 0;
  border-top: 1px solid var(--color-border);
  background: var(--color-surface);
}

.footer-tip {
  margin: 0;
  color: var(--color-text-muted);
  font-size: 12px;
  line-height: 1.5;
}

.confirm-line {
  margin: 0 0 6px;
  font-size: 14px;
}

.confirm-sub {
  margin: 0;
  color: var(--color-text-muted);
  font-size: 12px;
  line-height: 1.6;
}

.hint-warn {
  color: var(--color-error);
  font-size: 12px;
}
</style>
