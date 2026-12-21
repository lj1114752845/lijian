<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

const route = useRoute()
const title = computed(() => String(route.meta.title ?? '功能模块'))
</script>

<template>
  <div class="toolbar">
    <h1 class="title">{{ title }}</h1>
  </div>
</template>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  min-width: 0;
}

.title {
  margin: 0;
  font-size: var(--name-size);
  font-weight: 700;
  color: var(--color-text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
</style>
