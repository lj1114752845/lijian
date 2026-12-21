<script setup lang="ts">
import { NTabs, NTab } from 'naive-ui'
import type { WardTab } from '../types/bed'

defineProps<{
  tabs: WardTab[]
  activeId: string
}>()

defineEmits<{
  change: [id: string]
}>()
</script>

<template>
  <NTabs
    class="ward-tabs"
    type="line"
    :value="activeId"
    @update:value="$emit('change', String($event))"
  >
    <NTab v-for="tab in tabs" :key="tab.id" :name="tab.id">
      <div class="tab-label">
        <b>{{ tab.code }}</b>
        <span>{{ tab.count ?? 0 }}</span>
      </div>
    </NTab>
  </NTabs>
</template>

<style scoped>
.ward-tabs {
  height: var(--footer-h);
  display: flex;
  align-items: stretch;
}

.ward-tabs :deep(.n-tabs-nav),
.ward-tabs :deep(.n-tabs-nav-scroll-content),
.ward-tabs :deep(.n-tabs-wrapper),
.ward-tabs :deep(.n-tabs-tab-wrapper) {
  height: 100%;
}

.ward-tabs :deep(.n-tabs-tab) {
  padding: 0 16px;
  height: 100%;
  display: flex;
  align-items: center;
}

.tab-label {
  display: flex;
  flex-direction: column;
  align-items: center;
  line-height: 1.15;
}

.tab-label b {
  font-size: var(--name-size);
}

.tab-label span {
  font-size: var(--meta-size);
  font-weight: 400;
}
</style>
