<script setup lang="ts">
/**
 * 护评文书录入区（业务：填这份评估 + 存草稿/归档 + 看实时总分）。
 * 表单配置、记录、评分与保存动作由页面通过 ctx 提供；本组件只负责工具栏与承载 CE 表单。
 */
import { ref, watch, type Ref } from 'vue'
import { NButton, NEmpty, NIcon, NSpace, NScrollbar, NSpin, NTag, useMessage } from 'naive-ui'
import { MicOutline } from '@vicons/ionicons5'
import { CeSheetForm } from '@sheet/ce-gui'
import NurseLoading from '../../components/NurseLoading.vue'
import VoiceInputModal from '../../components/voice/VoiceInputModal.vue'
import { prepareSheetVoiceInput } from '../../components/voice/sheetVoiceFields'
import type {
  SheetVoiceField,
  SheetVoiceFieldState,
  SheetVoiceReviewRow,
} from '../../components/voice/sheetVoiceFields'
import { isWavRecorderSupported } from '../../composables/useWavRecorder'
import type { AssessEditorCtx } from './types'

const props = defineProps<{ ctx: AssessEditorCtx }>()

const message = useMessage()
const voiceSupported = isWavRecorderSupported()
const voiceShow = ref(false)
const voiceFields = ref<SheetVoiceField[]>([])
const voiceCurrentValues = ref<Record<string, string>>({})
const voiceApplying = ref(false)

interface VoiceEngine {
  getFieldState: (fieldCode: string) => SheetVoiceFieldState
  setFieldValue: (
    fieldCode: string,
    value: string | null,
    text?: string | null,
    additionalText?: string | null,
  ) => Promise<void>
}

interface AssessFormApi {
  ready?: boolean
  engine?: VoiceEngine
}

const {
  formConfig,
  formDocument,
  formRecord,
  formKey,
  formRef,
  formRenderError,
  formNotice,
  clearFormNotice,
  interactionMode,
  activeRecordId,
  sheetHasScores,
  liveScore,
  editorLoading,
  saving,
  patientId,
  visitId,
  operator,
  externalParams,
  host,
  ceEditorOptions,
  openPrintPreview,
  saveDraft,
  saveArchive,
  onScoreChange,
} = props.ctx

/** 模板 ref 绑定：把 CE 表单实例写回页面持有的 ref（父侧用它取分/校验） */
function bindFormRef(el: unknown) {
  ;(formRef as Ref<unknown>).value = el
}

function currentForm(): AssessFormApi | null {
  return (formRef.value as AssessFormApi | null) ?? null
}

function clearVoice() {
  voiceShow.value = false
  voiceFields.value = []
  voiceCurrentValues.value = {}
}

function openVoice() {
  if (interactionMode.value !== 'edit') {
    message.warning('已归档文书不能语音录入')
    return
  }
  if (!voiceSupported) {
    message.warning('当前访问方式不支持录音，请使用 HTTPS 或 localhost')
    return
  }
  const form = currentForm()
  if (!form?.ready || !form.engine || !formConfig.value) {
    message.warning('表单尚未就绪，请稍后再试')
    return
  }
  const payload = prepareSheetVoiceInput(formConfig.value, form.engine)
  if (!payload.fields.length) {
    message.warning('当前文书没有可语音录入的项')
    return
  }
  voiceFields.value = payload.fields
  voiceCurrentValues.value = payload.currentValues
  voiceShow.value = true
}

async function onVoiceConfirm(rows: SheetVoiceReviewRow[]) {
  const engine = currentForm()?.engine
  if (!engine) {
    message.error('表单未就绪，无法回填')
    return
  }
  voiceApplying.value = true
  try {
    // 与人工输入共用 engine.setFieldValue：onFieldChange、校验、评分、triggerFields 脚本都会执行
    for (const item of rows) {
      await engine.setFieldValue(item.code, item.value)
    }
    message.success(`已回填 ${rows.length} 项`)
    clearVoice()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '回填失败')
  } finally {
    voiceApplying.value = false
  }
}

watch([formKey, interactionMode], () => {
  if (voiceShow.value) clearVoice()
})
</script>

<template>
    <section class="editor-pane">
      <div class="editor-toolbar">
        <div class="editor-title">
          <template v-if="formConfig">
            {{ formConfig.name }}
            <NTag
              v-if="interactionMode === 'disabled'"
              size="small"
              type="success"
              :bordered="false"
            >
              已归档
            </NTag>
            <NTag v-else-if="activeRecordId" size="small" type="warning" :bordered="false">草稿</NTag>
            <NTag v-else size="small" type="info" :bordered="false">新建</NTag>
            <NTag
              v-if="sheetHasScores && liveScore != null"
              size="small"
              type="error"
              :bordered="false"
            >
              总分 {{ liveScore }}
            </NTag>
          </template>
          <span v-else class="hint">点击左侧文书旁的 + 开始录入</span>
        </div>
        <NSpace>
          <NButton
            v-if="interactionMode === 'edit'"
            :disabled="!formConfig || editorLoading || saving || voiceApplying"
            :loading="voiceApplying"
            @click="openVoice"
          >
            <template #icon>
              <NIcon :component="MicOutline" />
            </template>
            语音录入
          </NButton>
          <!-- 归档后主界面已是只读纸面呈现，无需再开纸面预览抽屉 -->
          <NButton
            v-if="interactionMode === 'edit'"
            :disabled="!formConfig || editorLoading"
            @click="openPrintPreview"
          >
            纸面预览
          </NButton>
          <NButton
            :disabled="!formConfig || editorLoading || interactionMode !== 'edit'"
            :loading="saving"
            @click="saveDraft"
          >
            草稿
          </NButton>
          <NButton
            type="primary"
            :disabled="!formConfig || editorLoading || interactionMode !== 'edit'"
            :loading="saving"
            @click="saveArchive"
          >
            保存
          </NButton>
        </NSpace>
      </div>
      <div class="editor-body">
        <div v-if="formNotice" class="form-notice" role="alert">
          <span class="form-notice__text">{{ formNotice }}</span>
          <button type="button" class="form-notice__close" aria-label="关闭" @click="clearFormNotice">
            ×
          </button>
        </div>
        <NScrollbar v-if="formConfig" class="editor-scroll" x-scrollable>
          <div class="editor-inner">
            <div v-if="formRenderError" class="form-error">表单渲染失败：{{ formRenderError }}</div>
            <CeSheetForm
              :key="`${formKey}:${formConfig.code}`"
              :ref="bindFormRef"
              class="sheet-form"
              :config="formConfig"
              :document="formDocument"
              :record="formRecord ?? undefined"
              :patient-id="patientId || null"
              :visit-id="visitId || null"
              :operator="operator"
              :external-params="externalParams"
              :host="host"
              :editor-options="ceEditorOptions"
              :interaction-mode="interactionMode"
              @score-change="onScoreChange"
            />
          </div>
        </NScrollbar>
        <div v-else class="editor-empty">
          <NEmpty description="点击左侧文书旁的 + 开始录入" />
        </div>
        <div v-if="editorLoading" class="editor-loading-mask">
          <NSpin :rotate="false" :size="72">
          <template #icon><NurseLoading :size="72" text="" bare /></template>
          <template #description>正在加载文书…</template>
        </NSpin>
        </div>
      </div>

      <VoiceInputModal
        v-model:show="voiceShow"
        :fields="voiceFields"
        :current-values="voiceCurrentValues"
        :row-label="formConfig?.name ?? ''"
        :applying="voiceApplying"
        @confirm="onVoiceConfirm"
        @cancel="clearVoice"
      />
    </section>
</template>

<style scoped>
.editor-pane {
  flex: 1 1 auto;
  min-width: 320px;
  min-height: 0;
  align-self: stretch;
  display: flex;
  flex-direction: column;
  background: var(--color-surface);
  overflow: hidden;
}

.editor-toolbar {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 48px;
  padding: 10px 16px;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-surface);
}

.editor-title {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 15px;
  font-weight: 700;
  color: var(--color-text);
  min-width: 0;
}
.hint {
  font-weight: 400;
  color: var(--color-text-muted);
}

.editor-body {
  /* 桌面底 / 滚动视口：宿主负责；CeSheetForm 只占纸张自适应宽高 */
  position: relative;
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--color-page);
}
.form-notice {
  flex: none;
  z-index: 3;
  display: flex;
  align-items: flex-start;
  gap: 10px;
  margin: 10px 12px 0;
  padding: 10px 12px;
  border-radius: 8px;
  border: 1px solid var(--mix-color-error-40-color-border);
  background: var(--mix-color-error-12-color-surface);
  color: var(--color-error);
  box-shadow: 0 4px 14px rgba(var(--color-error-rgb), 0.12);
}

.form-notice__text {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  line-height: 1.45;
  font-weight: 600;
}
.form-notice__close {
  flex: none;
  border: 0;
  background: transparent;
  color: inherit;
  font-size: 18px;
  line-height: 1;
  cursor: pointer;
  padding: 0 2px;
  opacity: 0.75;
}

.form-notice__close:hover {
  opacity: 1;
}
.editor-scroll {
  flex: 1 1 auto;
  min-height: 0;
}

.editor-inner {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 20px 24px 32px;
  box-sizing: border-box;
  min-height: 100%;
}

.sheet-form {
  display: block;
  /* 随 CE 纸面 max-content，禁止拉满视口宽（CSS 缩放 canvas 会糊） */
  width: max-content;
  max-width: none;
  min-height: 280px;
  box-sizing: border-box;
}

.sheet-form :deep(.sheet-ce-shell),
.sheet-form :deep(.sheet-ce-shell__paper),
.sheet-form :deep(.sheet-ce-shell__editor-host) {
  width: max-content;
  max-width: none;
}

.sheet-form :deep(.sheet-ce-shell__editor-host canvas) {
  max-width: none !important;
}

.sheet-form :deep(.n-spin-container),
.sheet-form :deep(.n-spin-content) {
  min-height: 240px;
}
.form-error {
  margin-bottom: 12px;
  padding: 10px 12px;
  border-radius: 8px;
  background: rgba(var(--color-error-rgb), 0.1);
  color: var(--color-error);
  font-size: 13px;
}

.editor-empty {
  flex: 1;
  min-height: 280px;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 48px 16px 64px;
  box-sizing: border-box;
}
.editor-loading-mask {
  position: absolute;
  inset: 0;
  z-index: 2;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(var(--color-surface-rgb), 0.72);
}





</style>
