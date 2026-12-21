<script setup lang="ts">
import WardPatientEmbedShell from '../components/WardPatientEmbedShell.vue'
import LabExamView from './LabExamView.vue'
</script>

<template>
  <WardPatientEmbedShell title="检查检验">
    <template #default="{ cureNo, reloadToken }">
      <LabExamView
        :key="`${cureNo || 'none'}-${reloadToken}`"
        :cure-no="cureNo"
        embedded
        empty-hint="请选择病人后查看检查检验"
      />
    </template>
  </WardPatientEmbedShell>
</template>
