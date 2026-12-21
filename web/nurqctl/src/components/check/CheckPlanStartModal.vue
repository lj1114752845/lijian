<script setup lang="ts">
import { NButton, NModal, NScrollbar, NSpace } from 'naive-ui'
import type { StartTarget } from '../../views/qc/usePlanStart'

const show = defineModel<boolean>('show', { required: true })

defineProps<{
  starting: boolean
  startTarget: StartTarget | null
}>()

const emit = defineEmits<{
  confirm: [notifyAssignee: boolean]
}>()
</script>

<template>
  <NModal
    v-model:show="show"
    preset="card"
    title="开始检查"
    style="width: 480px"
    :mask-closable="false"
  >
    <template v-if="startTarget">
      <p class="start-lead">
        {{ startTarget.mode === 'batch' ? '整组开始' : '开始' }}「{{ startTarget.title }}」：共
        {{ startTarget.plannedCount }} 个待执行病区。
      </p>
      <NScrollbar style="max-height: 120px; margin-bottom: 12px">
        <p class="start-wards">{{ startTarget.wardLabels.join('、') }}</p>
      </NScrollbar>
      <p class="start-hint">默认不通知执行人（暗查/夜查可选用）。通知须点右侧按钮，避免误点。</p>
    </template>
    <template #footer>
      <NSpace justify="end">
        <NButton :disabled="starting" @click="show = false">取消</NButton>
        <NButton type="primary" :loading="starting" @click="emit('confirm', false)">
          仅开始，不通知
        </NButton>
        <NButton :loading="starting" @click="emit('confirm', true)">开始并通知执行人</NButton>
      </NSpace>
    </template>
  </NModal>
</template>

<style scoped>
.start-lead {
  margin: 0 0 8px;
  font-size: 14px;
  line-height: 1.5;
}

.start-wards {
  margin: 0;
  font-size: 13px;
  color: var(--color-text-secondary);
  line-height: 1.5;
}

.start-hint {
  margin: 0;
  font-size: 12px;
  color: var(--color-text-muted);
  line-height: 1.45;
}
</style>
