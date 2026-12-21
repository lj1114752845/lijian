<script setup lang="ts">
import DataPanelSettings from './DataPanelSettings.vue'
import type { DashDataPanelConfig } from './types'

defineProps<{ config: DashDataPanelConfig }>()
defineEmits<{ 'update:config': [DashDataPanelConfig] }>()
</script>

<template>
  <DataPanelSettings
    kind="chart"
    :config="config"
    @update:config="(c) => $emit('update:config', c)"
  />
</template>
