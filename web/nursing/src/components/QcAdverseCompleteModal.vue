<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { NModal, NScrollbar, useMessage } from 'naive-ui'
import { SheetForm } from '@sheet/dom-gui'
import type { SheetFormHost } from '@sheet/dom-gui'
import type { RecordData, SheetConfigData } from '@sheet/core'
import '@sheet/dom-gui/style.css'

import type { NurseTaskItem } from '../api/nurseTasks'
import { ApiError } from '../api/http'
import {
  completeQcAdverseTask,
  parseQcAdverseEvidenceConfig,
  parseQcAdverseEvidenceRecord,
  qcAdverseActionId,
  qcAdverseEvidenceKey,
  qcAdverseReturnReason,
} from '../utils/qcAdverseTask'
import { createQcAdverseUploadHost } from '../utils/qcAdverseUploadHost'

const props = defineProps<{
  show: boolean
  task: NurseTaskItem | null
  wardCode?: string | null
  /** 只读查看已提交证据 */
  readonly?: boolean
}>()

const emit = defineEmits<{
  'update:show': [boolean]
  done: []
}>()

const message = useMessage()
const submitting = ref(false)
const formRef = ref<{
  exportJSON: () => RecordData
  validateAll: () => Promise<{ valid: boolean; errors: Record<string, string[]> }>
} | null>(null)

const emptyConfig: SheetConfigData = {
  code: 'QC_ADVERSE_EVIDENCE',
  name: '整改完成证据',
  enabled: 1,
  items: [],
}

const config = computed((): SheetConfigData => {
  if (!props.task) return emptyConfig
  return parseQcAdverseEvidenceConfig(props.task) || emptyConfig
})

const hasItems = computed(() => (config.value.items?.length ?? 0) > 0)

const initialRecord = computed((): RecordData | null =>
  props.task ? parseQcAdverseEvidenceRecord(props.task, !props.readonly) : null,
)

const returnReason = computed((): string | null =>
  props.readonly ? null : props.task ? qcAdverseReturnReason(props.task) : null,
)

const host = computed((): SheetFormHost => createQcAdverseUploadHost(props.wardCode))

const modalTitle = computed(() => (props.readonly ? '查看完成证据' : '完成整改措施'))

watch(
  () => props.show,
  () => {
    formRef.value = null
  },
)

function setShow(v: boolean) {
  emit('update:show', v)
}

async function onPositive(): Promise<boolean> {
  if (props.readonly) {
    setShow(false)
    return true
  }
  const row = props.task
  if (!row) return false
  if (qcAdverseActionId(row) == null) {
    message.error('整改措施编号缺失')
    return false
  }
  submitting.value = true
  try {
    let evidenceData: RecordData | null = null
    if (hasItems.value) {
      const api = formRef.value
      if (!api) {
        message.warning('表单未就绪')
        return false
      }
      const result = await api.validateAll()
      if (!result.valid) {
        const first = Object.values(result.errors).flat()[0]
        message.warning(first || '请完善完成证据')
        return false
      }
      evidenceData = api.exportJSON()
    }
    await completeQcAdverseTask(row, {
      evidenceKey: qcAdverseEvidenceKey(row),
      evidenceData: evidenceData as unknown as Record<string, unknown> | null,
    })
    message.success('已完成')
    emit('done')
    setShow(false)
    return true
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '操作失败')
    return false
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <NModal
    :show="show"
    preset="dialog"
    :title="modalTitle"
    :positive-text="readonly ? '关闭' : '完成'"
    :negative-text="readonly ? undefined : '取消'"
    :loading="submitting"
    style="width: 560px"
    :content-style="{ overflow: 'hidden' }"
    @update:show="setShow"
    @positive-click="onPositive"
  >
    <NScrollbar style="max-height: min(62vh, 560px)">
      <div class="scroll-body">
        <p v-if="returnReason" class="hint return">打回原因：{{ returnReason }}</p>
        <p v-if="!readonly" class="hint">{{ task?.content || '确认已落实该整改措施？' }}</p>
        <p v-else class="hint">{{ task?.title || task?.content || '已提交证据' }}</p>
        <SheetForm
          v-if="show && hasItems"
          ref="formRef"
          :config="config"
          :record="initialRecord"
          :host="host"
          :interaction-mode="readonly ? 'disabled' : 'edit'"
        />
        <p v-else-if="!hasItems" class="empty">
          {{ readonly ? '无证据表单内容' : '无额外完成要求，确认即可完成。' }}
        </p>
      </div>
    </NScrollbar>
  </NModal>
</template>

<style scoped>
.scroll-body {
  padding-right: 12px;
}
.hint {
  margin: 0 0 12px;
  color: var(--color-text-secondary);
  font-size: 13px;
}
.hint.return {
  color: var(--color-error);
}
.empty {
  margin: 0;
  color: var(--color-text-muted);
  font-size: 13px;
}
</style>
