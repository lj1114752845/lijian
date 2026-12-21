<script setup lang="ts">
import WardPatientEmbedShell from '../components/WardPatientEmbedShell.vue'
import VitalsView from './VitalsView.vue'
</script>

<template>
  <WardPatientEmbedShell title="体温单">
    <template #default="{ cureNo, patient, reloadToken }">
      <VitalsView
        :key="`${cureNo || 'none'}-${reloadToken}`"
        :cure-no="cureNo"
        :patient="patient"
        embedded
        empty-hint="请选择病人后录入体温单"
      />
    </template>
  </WardPatientEmbedShell>
</template>
