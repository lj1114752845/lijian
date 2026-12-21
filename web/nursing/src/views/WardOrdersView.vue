<script setup lang="ts">
import { ref } from 'vue'
import { NSelect } from 'naive-ui'
import type { SelectOption } from 'naive-ui'
import WardPatientEmbedShell from '../components/WardPatientEmbedShell.vue'
import PatientOrdersView from './PatientOrdersView.vue'

const longTempFilter = ref('')

const LONG_TEMP_OPTIONS: SelectOption[] = [
  { label: '全部', value: '' },
  { label: '长期', value: 'LONG' },
  { label: '临时', value: 'TEMP' },
]
</script>

<template>
  <WardPatientEmbedShell title="医嘱">
    <template #toolbar-extra>
      <NSelect
        v-model:value="longTempFilter"
        :options="LONG_TEMP_OPTIONS"
        size="small"
        style="width: 100px"
      />
    </template>
    <template #default="{ cureNo, reloadToken }">
      <PatientOrdersView
        :key="`${cureNo || 'none'}-${reloadToken}`"
        :cure-no="cureNo"
        v-model:long-temp-filter="longTempFilter"
        embedded
        empty-hint="请选择病人后查看医嘱"
      />
    </template>
  </WardPatientEmbedShell>
</template>
