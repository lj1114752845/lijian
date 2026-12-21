<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { NButton, NDataTable, NEmpty, NSpace, NSpin, useMessage } from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import { listAllergies, type AllergyItem } from '../api/allergy'
import { listMetadataLookups, type MetadataLookup } from '../api/lookup'
import { useRealtimeReload } from '../composables/useRealtimeReload'
import { formatDateTime } from '../utils/format'
import NurseLoading from '../components/NurseLoading.vue'

const route = useRoute()
const message = useMessage()
const cureNo = computed(() => String(route.query.cureNo ?? '').trim())

const loading = ref(false)
const allergies = ref<AllergyItem[]>([])
const allergyTypes = ref<MetadataLookup[]>([])

const allergyTypeNameByCode = computed(() => {
  const m = new Map<string, string>()
  for (const t of allergyTypes.value) m.set(t.code, t.name)
  return m
})

async function loadLookups() {
  try {
    allergyTypes.value = await listMetadataLookups('ALLERGY_TYPE')
  } catch (e) {
    message.error(e instanceof Error ? e.message : '字典加载失败')
  }
}

async function load() {
  if (!cureNo.value) {
    allergies.value = []
    return
  }
  loading.value = true
  try {
    allergies.value = await listAllergies(cureNo.value)
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

const allergyCols = computed<DataTableColumns<AllergyItem>>(() => [
  { title: '过敏原', key: 'allergenName', minWidth: 120 },
  { title: '编码', key: 'allergenCode', width: 100 },
  {
    title: '类型',
    key: 'allergyType',
    width: 80,
    render: (r) =>
      (r.allergyType && allergyTypeNameByCode.value.get(r.allergyType)) || r.allergyType || '—',
  },
  { title: '反应', key: 'reaction', minWidth: 120, render: (r) => r.reaction || '—' },
  {
    title: '来源',
    key: 'source',
    width: 88,
    render: (r) => r.source || '—',
  },
  {
    title: '时间',
    key: 'recordedTime',
    width: 160,
    render: (r) => (r.recordedTime ? formatDateTime(r.recordedTime) : '—'),
  },
])

onMounted(async () => {
  await loadLookups()
  await load()
})
watch(cureNo, () => void load())
useRealtimeReload(load, {
  types: ['PATIENT_CHANGED'],
  cureNo,
  ops: ['ALLERGY'],
})
</script>

<template>
  <div class="page">
    <div v-if="!cureNo" class="empty"><NEmpty description="请先选择病人" /></div>
    <NSpin v-else :show="loading" :rotate="false" :size="72">
          <template #icon><NurseLoading :size="72" text="" bare /></template>
          <template #description>加载中…</template>
      <NSpace justify="space-between" align="center" class="toolbar">
        <span class="hint">过敏史由医院系统同步，仅供查看</span>
        <NButton size="small" @click="load">刷新</NButton>
      </NSpace>
      <NDataTable
        v-if="allergies.length"
        :columns="allergyCols"
        :data="allergies"
        size="small"
        :bordered="false"
      />
      <NEmpty v-else description="暂无过敏史" class="empty-block" />
    </NSpin>
  </div>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
  box-sizing: border-box;
  padding: 12px 16px;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 10px;
}
.toolbar {
  margin: 8px 0 12px;
}
.hint {
  font-size: 13px;
  color: var(--color-text-secondary);
}
.empty {
  padding: 48px;
}
.empty-block {
  padding: 32px 0;
}
</style>
