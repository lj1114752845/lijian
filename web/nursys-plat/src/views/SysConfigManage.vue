<script setup lang="ts">
import { NCard } from 'naive-ui'
import SysConfigTable from '../components/sysconfig/SysConfigTable.vue'
</script>

<template>
  <NCard :bordered="false" class="page page-fill" title="系统配置">
    <SysConfigTable />
  </NCard>
</template>

<style scoped>
:deep(.n-card__content) {
  display: flex;
  flex-direction: column;
  padding-top: 8px;
}
</style>
