<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { NModal, NScrollbar, useMessage } from 'naive-ui'
import { SheetForm } from '@sheet/dom-gui'
import type { SheetFormHost } from '@sheet/dom-gui'
import type { RecordData, SheetConfigData } from '@sheet/core'
import '@sheet/dom-gui/style.css'
import type { QcCheckEvidenceForm } from '../api/check'
import { createQcAdverseUploadHost } from '../utils/qcAdverseUploadHost'

const props = withDefaults(
  defineProps<{
    show: boolean
    form: QcCheckEvidenceForm | null
    wardCode?: string | null
    /** 只读查看（自查病区已交证等） */
    readonly?: boolean
  }>(),
  { readonly: false },
)

const emit = defineEmits<{
  'update:show': [boolean]
  done: [key: string, data: Record<string, unknown>]
}>()

const message = useMessage()
const formRef = ref<{
  exportJSON: () => RecordData
  validateAll: () => Promise<{ valid: boolean; errors: Record<string, string[]> }>
} | null>(null)

function parseConfig(raw: string | null | undefined): SheetConfigData | null {
  if (!raw?.trim()) return null
  try {
    const cfg = JSON.parse(raw) as SheetConfigData
    return cfg && Array.isArray(cfg.items) ? cfg : null
  } catch {
    return null
  }
}

function parseRecord(raw: string | null | undefined, forEdit: boolean): RecordData | null {
  if (!raw?.trim()) return null
  try {
    const data = JSON.parse(raw) as RecordData
    if (!data || typeof data !== 'object') return null
    // 编辑时改回草稿态便于改填；只读保留原状态
    if (forEdit && data.record) return { ...data, record: { ...data.record, status: 1 } }
    return data
  } catch {
    return null
  }
}

const config = computed(() => parseConfig(props.form?.config))
const hasItems = computed(() => (config.value?.items?.length ?? 0) > 0)
const initialRecord = computed(() => parseRecord(props.form?.data, !props.readonly))
const host = computed((): SheetFormHost => createQcAdverseUploadHost(props.wardCode))
const title = computed(() => {
  const name = (props.form?.name || '').trim() || '证据'
  return props.readonly ? `查看${name}` : `填写${name}`
})

watch(
  () => [props.show, props.form?.key] as const,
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
  const target = props.form
  if (!target) return false
  if (!hasItems.value || !config.value) {
    emit('done', target.key, {})
    setShow(false)
    return true
  }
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
  emit('done', target.key, api.exportJSON() as unknown as Record<string, unknown>)
  setShow(false)
  return true
}
</script>

<template>
  <NModal
    :show="show"
    preset="dialog"
    :title="title"
    :positive-text="readonly ? '关闭' : '确认'"
    :negative-text="readonly ? undefined : '取消'"
    style="width: 560px"
    :content-style="{ overflow: 'hidden' }"
    :z-index="2100"
    @update:show="setShow"
    @positive-click="onPositive"
  >
    <NScrollbar style="max-height: min(62vh, 560px)">
      <SheetForm
        v-if="show && hasItems && config"
        ref="formRef"
        :config="config"
        :record="initialRecord"
        :host="host"
        :interaction-mode="readonly ? 'disabled' : 'edit'"
      />
      <p v-else class="empty">{{ readonly ? '暂无证据内容' : '无额外填写项，确认即可。' }}</p>
    </NScrollbar>
  </NModal>
</template>

<style scoped>
.empty {
  margin: 0;
  color: var(--color-text-muted);
  font-size: 13px;
}
</style>
