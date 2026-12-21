<script setup lang="ts">
import { NCard, NResult } from 'naive-ui'
</script>

<template>
  <NCard :bordered="false" class="page">
    <NResult
      status="warning"
      title="暂无可用功能"
      description="当前账号未分配质控相关权限，请联系管理员开通。"
    />
  </NCard>
</template>

<style scoped>
.page {
  min-height: 280px;
  display: flex;
  align-items: center;
  justify-content: center;
}
</style>
