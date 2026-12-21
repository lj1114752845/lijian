<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { NCard, NResult } from 'naive-ui'

const route = useRoute()
const title = computed(() => String(route.meta.title ?? '功能模块'))
</script>

<template>
  <NCard :bordered="false" class="page page-fill">
    <NResult status="info" :title="title" description="功能即将开放，敬请期待。" />
  </NCard>
</template>

<style scoped>
</style>
