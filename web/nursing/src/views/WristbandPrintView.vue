<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import {
  NButton,
  NCard,
  NEmpty,
  NSelect,
  NSpace,
  NSpin,
  NText,
  useMessage,
} from 'naive-ui'
import type { SelectOption } from 'naive-ui'
import { listLabelPrintPatients, type LabelPrintPatientRow } from '../api/labelPrint'
import LabelCanvas from '../components/label/LabelCanvas.vue'
import WardPicker from '../components/WardPicker.vue'
import { loadWristLabelLayout } from '../composables/useLabelLayout'
import { useWorkingWard } from '../composables/useWorkingWard'
import { useRealtimeReload } from '../composables/useRealtimeReload'
import { printLabelLayout } from '../label/printLabel'
import { formatPatientLabel } from '../utils/format'
import type { LabelLayout } from '../types/labelLayout'
import NurseLoading from '../components/NurseLoading.vue'

const message = useMessage()
const { wardCode, wardMatchKeys, loadWards } = useWorkingWard()

const loading = ref(false)
const printing = ref(false)
const patients = ref<LabelPrintPatientRow[]>([])
const selectedCureNo = ref<string | null>(null)
const layout = ref<LabelLayout | null>(null)
const layoutHint = ref('')

const selected = computed(
  () => patients.value.find((p) => (p.cureNo ?? '') === selectedCureNo.value) ?? null,
)

const previewRow = computed(() => selected.value)

const patientOptions = computed<SelectOption[]>(() =>
  patients.value.map((p) => {
    const cureNo = (p.cureNo ?? '').trim()
    const label =
      (p.displayLabel ?? '').trim() || formatPatientLabel(p.bedNo, p.name, cureNo) || cureNo
    return { value: cureNo, label }
  }),
)

async function loadLayout() {
  const r = await loadWristLabelLayout(wardCode.value || null)
  layout.value = r.layout
  layoutHint.value = r.fromServer
    ? r.scope === 'WARD'
      ? `病区模板（${r.wardCode}）`
      : '全院默认模板'
    : '系统内置模板（尚未保存过）'
}

async function loadPatients() {
  if (!wardCode.value) {
    patients.value = []
    selectedCureNo.value = null
    return
  }
  loading.value = true
  try {
    patients.value = await listLabelPrintPatients(wardCode.value)
    if (selectedCureNo.value && !patients.value.some((p) => p.cureNo === selectedCureNo.value)) {
      selectedCureNo.value = null
    }
  } catch (e) {
    patients.value = []
    message.error(e instanceof Error ? e.message : '加载病人失败')
  } finally {
    loading.value = false
  }
}

async function reload() {
  await Promise.all([loadLayout(), loadPatients()])
}

watch(wardCode, () => {
  void reload()
})

useRealtimeReload(loadPatients, {
  types: ['PATIENT_CHANGED'],
  wardKeys: wardMatchKeys,
})

onMounted(async () => {
  await loadWards()
  await reload()
})

async function onPrint() {
  if (!selected.value || !layout.value || !previewRow.value) {
    message.warning('请先选择病人')
    return
  }
  const cureNo = (selected.value.cureNo ?? '').trim()
  if (!cureNo) {
    message.error('病人缺少诊疗号，无法打印腕带')
    return
  }
  printing.value = true
  try {
    await printLabelLayout(layout.value, previewRow.value)
  } catch (e) {
    message.error(e instanceof Error ? e.message : '打印失败')
  } finally {
    printing.value = false
  }
}
</script>

<template>
  <div class="page page-fill print-page">
    <NCard :bordered="false" title="腕带打印" class="head">
      <template #header-extra>
        <NSpace align="center">
          <WardPicker />
          <NSpin :show="loading" :rotate="false" :size="28" class="nurse-loading-inline">
          <template #icon><NurseLoading :size="28" text="" bare /></template>
            <NSelect
              v-model:value="selectedCureNo"
              filterable
              clearable
              placeholder="选择病人"
              :options="patientOptions"
              :disabled="!wardCode"
              style="width: 260px"
            />
          </NSpin>
          <NButton
            type="primary"
            :disabled="!selected"
            :loading="printing"
            @click="onPrint"
          >
            打印腕带
          </NButton>
        </NSpace>
      </template>
      <NText depth="3">
        病人列表来自存储过程 usp_label_print_list（列别名即绑定字段）；码默认绑 cureNo。布局：{{ layoutHint }}
      </NText>
    </NCard>

    <NCard size="small" title="预览" class="preview-card">
      <template v-if="layout && previewRow">
        <div class="preview-box">
          <LabelCanvas :layout="layout" :row="previewRow" unit="px" />
        </div>
        <NText depth="3" class="size-hint">
          {{ layout.widthMm }} × {{ layout.heightMm }} mm ·
          {{ previewRow.bedNo || '-' }}床 {{ previewRow.name || previewRow.cureNo }}
        </NText>
      </template>
      <NEmpty v-else description="请选择病人以预览腕带" />
    </NCard>
  </div>
</template>

<style scoped>
.print-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 0;
}
.head {
  flex: 0 0 auto;
}
.preview-card {
  flex: 1 1 auto;
  min-height: 0;
  overflow: auto;
}
.preview-box {
  overflow: auto;
  background: #f3f5f8;
  border-radius: 8px;
  padding: 16px;
}
.size-hint {
  display: block;
  margin-top: 10px;
}
</style>
