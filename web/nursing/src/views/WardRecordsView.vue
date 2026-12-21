<script setup lang="ts">
import WardPatientEmbedShell from '../components/WardPatientEmbedShell.vue'
import BedSheetRecordView from './BedSheetRecordView.vue'
</script>

<template>
  <WardPatientEmbedShell title="护理记录">
    <template #default="{ cureNo, patient, reloadToken }">
      <BedSheetRecordView
        :key="`${cureNo || 'none'}-${reloadToken}`"
        :patient="patient"
        empty-hint="请选择病人后录入记录"
      />
    </template>
  </WardPatientEmbedShell>
</template>
