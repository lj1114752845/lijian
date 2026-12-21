<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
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
  broadcastNotice,
  listNoticeCandidates,
  previewNoticeRecipients,
  type NoticeBroadcastReq,
  type NoticeLevel,
  type NoticeRecipient,
  type NoticeScope,
} from '../api/notices'
import { ApiError } from '../api/http'
import { hasPermission } from '../data/menus'
import { injectSession } from '../composables/useSession'
import { useWorkingWard } from '../composables/useWorkingWard'

/**
 * 通知管理 · 发送表单（NoticeCenterView 的「发通知」页）。
 * 布局：标签左列 + 控件右列的栅格；「发送」固定在表单底部操作栏。
 * 发送范围由后端强校验；点「发送」先预览收件人数做二次确认，确认后才真正发。
 */
const emit = defineEmits<{ sent: [] }>()

const message = useMessage()
const { session } = injectSession()
const { wardCode, wardName, loading: wardLoading, loadWards } = useWorkingWard()

const level = ref<NoticeLevel>('NORMAL')
const scope = ref<NoticeScope>('WARD')
const title = ref('')
const content = ref('')
/** 是否同时发往病区大屏；默认不发 */
const screenEnabled = ref(false)
/** 指定人员：直接存工号数组（下拉多选） */
const empNos = ref<string[]>([])

const candidates = ref<NoticeRecipient[]>([])
const loadingCandidates = ref(false)
const confirming = ref(false)
const confirmShow = ref(false)
const confirmCount = ref(0)
const sending = ref(false)

const perms = computed(() => session.value?.user?.permissions)
const reserved = computed(() => session.value?.user?.reserved === true)
const canAll = computed(() => hasPermission(perms.value, 'notice:send-all', reserved.value))
const selfEmpNo = computed(() => session.value?.user?.empNo?.trim().toUpperCase() ?? '')

const scopeOptions = computed(() => {
  const wardLabel = wardName.value ? `本病区（${wardName.value}）` : '本病区'
  const opts = [
    { label: wardLabel, value: 'WARD' },
    { label: '指定人员', value: 'LIST' },
  ]
  if (canAll.value) opts.push({ label: '全院', value: 'ALL' })
  return opts
})

const candidateOptions = computed(() =>
  candidates.value
    .filter((c) => c.empNo.trim().toUpperCase() !== selfEmpNo.value)
    .map((c) => ({ label: `${c.name}（${c.empNo}）`, value: c.empNo })),
)

const levelHint = computed(() =>
  level.value === 'IMPORTANT'
    ? '护士 PC / App 强制弹窗，必须点「我知道了」才消失；未确认时重连、重登继续弹。'
    : '进入通知栏显示未读红点，点开即已读。',
)

const scopeHint = computed(() => {
  if (scope.value === 'ALL') return '全院群发，请确认内容无误。'
  if (scope.value === 'LIST') return '仅本病区在职护士，不含本人。'
  return wardCode.value ? `发送给 ${wardCode.value} 病区在职护士，不含本人。` : ''
})

async function loadCandidates() {
  if (!wardCode.value) return
  loadingCandidates.value = true
  try {
    candidates.value = await listNoticeCandidates(wardCode.value)
    empNos.value = empNos.value.filter((no) => no.trim().toUpperCase() !== selfEmpNo.value)
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '加载人员失败')
  } finally {
    loadingCandidates.value = false
  }
}

// 切到「指定人员」时按需拉取；切走保留已选，避免误清空
watch(scope, (v) => {
  if (v === 'LIST' && candidates.value.length === 0) void loadCandidates()
})

// 大屏只对重要通知开放；切回普通时清掉勾选，避免把标记带进请求
watch(level, (v) => {
  if (v !== 'IMPORTANT') screenEnabled.value = false
})

onMounted(() => {
  // 顶栏固定病区时没有 WardPicker 触发加载，这里兜底；共享 promise，不会重复请求
  void loadWards()
})

const canSubmit = computed(() => {
  if (!title.value.trim()) return false
  if (scope.value !== 'ALL' && (wardLoading.value || !wardCode.value)) return false
  if (scope.value === 'LIST' && empNos.value.length === 0) return false
  return true
})

function buildReq(): NoticeBroadcastReq {
  return {
    title: title.value.trim(),
    content: content.value.trim() || null,
    level: level.value,
    scope: scope.value,
    wardCode: scope.value === 'ALL' ? null : wardCode.value,
    empNos: scope.value === 'LIST' ? empNos.value : [],
    screenEnabled: level.value === 'IMPORTANT' ? screenEnabled.value : false,
  }
}

function resetForm() {
  title.value = ''
  content.value = ''
  empNos.value = []
  screenEnabled.value = false
}

/** 点「发送」：先取收件人数做二次确认（防误发全院），确认后才真正发。 */
async function onSendClick() {
  if (!canSubmit.value || confirming.value) return
  if (scope.value !== 'ALL' && !wardCode.value) {
    message.error('未选择工作病区')
    return
  }
  confirming.value = true
  try {
    const r = await previewNoticeRecipients(buildReq())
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
    const r = await broadcastNotice(buildReq())
    message.success(`已发送给 ${r.recipients} 人`)
    resetForm()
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
          <p v-if="scopeHint" class="field-hint" :class="{ 'field-hint--warn': scope === 'ALL' }">
            {{ scopeHint }}
          </p>
        </div>
      </div>

      <div v-if="scope === 'LIST'" class="field">
        <label class="field-label"><i class="req">*</i>收件人</label>
        <div class="field-control">
          <NSelect
            v-model:value="empNos"
            multiple
            filterable
            clearable
            :options="candidateOptions"
            :loading="loadingCandidates"
            placeholder="搜索姓名或工号，可多选"
            :max-tag-count="8"
            class="control-lg"
          />
          <p class="field-hint">已选 {{ empNos.length }} 人</p>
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
      <p class="footer-tip">重要消息会在护士 PC / App 强制弹窗，必须点「我知道了」才消失；普通消息只进通知栏。</p>
      <NButton
        type="primary"
        :loading="confirming || sending"
        :disabled="!canSubmit"
        @click="onSendClick"
      >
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
