<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { NInput, NModal, NScrollbar, useMessage } from 'naive-ui'
import { SheetForm } from '@sheet/dom-gui'
import type { SheetFormHost } from '@sheet/dom-gui'
import type { RecordData, SheetConfigData } from '@sheet/core'
import '@sheet/dom-gui/style.css'

import type { NurseTaskItem } from '../api/nurseTasks'
import { ApiError } from '../api/http'
import {
  completeQcCheckTask,
  hasQcCheckEvidenceFilled,
  isQcCheckItemLine,
  parseQcCheckEvidenceConfig,
  parseQcCheckEvidenceRecord,
  parseQcCheckEvidenceRecordForView,
  qcCheckEvidenceKey,
  qcCheckLineKind,
  qcCheckRefId,
} from '../utils/qcCheckTask'
import { qcAdverseReturnReason } from '../utils/qcAdverseTask'
import { createQcAdverseUploadHost } from '../utils/qcAdverseUploadHost'

const props = withDefaults(
  defineProps<{
    show: boolean
    task: NurseTaskItem | null
    wardCode?: string | null
    /** edit=交证完成；view=完成后只读查看 */
    mode?: 'edit' | 'view'
  }>(),
  { mode: 'edit' },
)

const emit = defineEmits<{
  'update:show': [boolean]
  done: []
}>()

const message = useMessage()
const submitting = ref(false)
const doneNote = ref('')
const formRef = ref<{
  exportJSON: () => RecordData
  validateAll: () => Promise<{ valid: boolean; errors: Record<string, string[]> }>
} | null>(null)

const isView = computed(() => props.mode === 'view')
const kind = computed(() => (props.task ? qcCheckLineKind(props.task) : 'CONFIRM'))
const isItem = computed(() => (props.task ? isQcCheckItemLine(props.task) : false))

const evidenceConfig = computed((): SheetConfigData | null => {
  if (!props.task || kind.value !== 'EVIDENCE') return null
  return parseQcCheckEvidenceConfig(props.task)
})

const config = computed((): SheetConfigData => {
  if (kind.value === 'EVIDENCE' && evidenceConfig.value) return evidenceConfig.value
  return { code: 'QC_CHECK', name: isItem.value ? '自查证据' : '检查整改', enabled: 1, items: [] }
})

const hasItems = computed(() => (config.value.items?.length ?? 0) > 0)

const initialRecord = computed((): RecordData | null => {
  if (!props.task || kind.value !== 'EVIDENCE') return null
  return isView.value
    ? parseQcCheckEvidenceRecordForView(props.task)
    : parseQcCheckEvidenceRecord(props.task)
})

const host = computed((): SheetFormHost => createQcAdverseUploadHost(props.wardCode))

const returnReason = computed((): string | null =>
  props.task ? qcAdverseReturnReason(props.task) : null,
)

const title = computed(() => {
  if (isView.value) {
    return isItem.value ? '查看自查证据' : '查看检查整改证据'
  }
  if (kind.value === 'EVIDENCE') return isItem.value ? '完成自查证据' : '完成检查整改证据'
  return isItem.value ? '确认自查' : '确认检查整改'
})

watch(
  () => [props.show, props.task?.id, props.mode] as const,
  () => {
    formRef.value = null
    doneNote.value = ''
  },
)

function setShow(v: boolean) {
  emit('update:show', v)
}

async function onPositive(): Promise<boolean> {
  if (isView.value) {
    setShow(false)
    return true
  }
  const row = props.task
  if (!row) return false
  if (qcCheckRefId(row) == null) {
    message.error(isItem.value ? '自查条目编号缺失' : '检查问题编号缺失')
    return false
  }
  submitting.value = true
  try {
    if (kind.value === 'EVIDENCE') {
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
          message.warning(first || '请完善证据')
          return false
        }
        evidenceData = api.exportJSON()
      }
      await completeQcCheckTask(row, {
        evidenceKey: qcCheckEvidenceKey(row),
        evidenceData: evidenceData as unknown as Record<string, unknown> | null,
      })
    } else {
      await completeQcCheckTask(row, {
        doneNote: doneNote.value.trim() || null,
      })
    }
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
    :title="title"
    :positive-text="isView ? '关闭' : '完成'"
    :negative-text="isView ? undefined : '取消'"
    :loading="submitting"
    style="width: 560px"
    :content-style="{ overflow: 'hidden' }"
    @update:show="setShow"
    @positive-click="onPositive"
  >
    <NScrollbar style="max-height: min(62vh, 560px)">
      <div class="scroll-body">
        <p class="hint">{{ task?.content || task?.title || (isView ? '完成证据' : '确认已落实？') }}</p>
        <p v-if="returnReason && !isView" class="hint return">打回原因：{{ returnReason }}</p>
        <SheetForm
          v-if="show && hasItems && kind === 'EVIDENCE'"
          ref="formRef"
          :config="config"
          :record="initialRecord"
          :host="host"
          :interaction-mode="isView ? 'disabled' : 'edit'"
        />
        <template v-else-if="!isView && kind === 'CONFIRM'">
          <NInput
            v-model:value="doneNote"
            type="textarea"
            :rows="3"
            placeholder="完成说明（可选）"
            maxlength="500"
            show-count
          />
        </template>
        <p v-else-if="isView && (!hasItems || !task || !hasQcCheckEvidenceFilled(task))" class="empty">
          暂无已提交的证据
        </p>
        <p v-else-if="!isView && !hasItems" class="empty">无额外填写项，确认即可完成。</p>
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
  color: var(--color-warning-text);
  background: rgba(var(--color-warning-rgb), 0.14);
  padding: 6px 8px;
  border-radius: 6px;
}
.empty {
  margin: 0;
  color: var(--color-text-muted);
  font-size: 13px;
}
</style>
