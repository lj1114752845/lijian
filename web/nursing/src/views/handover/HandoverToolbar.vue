<script setup lang="ts">
/**
 * 交班顶栏：日期 / 班次 / 开本班交班。
 */
import { NButton, NCard, NDatePicker, NFormItem, NSelect } from 'naive-ui'
import type { SelectOption } from 'naive-ui'

defineProps<{
  shiftDate: string
  shiftType: string
  shiftTypeOptions: SelectOption[]
  sourceHint: string
  loading: boolean
}>()

const emit = defineEmits<{
  (e: 'update:shiftDate', v: string | null): void
  (e: 'update:shiftType', v: string | null): void
  (e: 'create'): void
}>()
</script>

<template>
  <NCard :bordered="false" title="护理交班" class="toolbar-card">
    <!-- 基础 flex 替代 NSpace：naive-ui 2.45.3 Space 包裹层 key:1 写死，多子节点更新必报 Duplicate keys -->
    <div class="toolbar-space">
      <NFormItem label="日期" label-placement="left" :show-feedback="false">
        <NDatePicker
          :formatted-value="shiftDate || null"
          value-format="yyyy-MM-dd"
          type="date"
          clearable
          @update:formatted-value="(v: string | null) => emit('update:shiftDate', v)"
        />
      </NFormItem>
      <NFormItem label="班次" label-placement="left" :show-feedback="false">
        <NSelect
          :value="shiftType || null"
          :options="shiftTypeOptions"
          :consistent-menu-width="false"
          style="width: 200px"
          placeholder="选择班次"
          @update:value="(v: string | null) => emit('update:shiftType', v)"
        />
      </NFormItem>
      <span class="source-hint">{{ sourceHint }}</span>
      <NButton type="primary" :loading="loading" :disabled="!shiftType" @click="emit('create')">
        开本班交班
      </NButton>
    </div>
  </NCard>
</template>

<style scoped>
.toolbar-card {
  flex-shrink: 0;
}

.toolbar-space {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 12px;
}

.source-hint {
  font-size: 13px;
  color: var(--color-text-secondary);
}
</style>
