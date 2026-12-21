<script setup lang="ts">
/**
 * 病区综述抽屉（业务：给接班护士写全班总体情况）。
 * 综述内容直接写进当前班次草稿（detail.shift.summary），随「确认交班」一并保存；
 * 已接班且有修改权限时提供「保存修改」。
 */
import { NButton, NDrawer, NDrawerContent, NInput } from 'naive-ui'
import type { HandShiftDetail } from '../../types/handover'
import { formatDateTime } from '../../utils/format'

defineProps<{
  show: boolean
  detail: HandShiftDetail | null
  editable: boolean
  loading: boolean
}>()

const emit = defineEmits<{
  (e: 'update:show', v: boolean): void
  (e: 'save-confirmed'): void
}>()
</script>

<template>
  <NDrawer
    :show="show"
    :width="420"
    placement="right"
    @update:show="(v: boolean) => emit('update:show', v)"
  >
    <NDrawerContent title="病区综述" closable>
      <template v-if="detail">
        <NInput
          v-model:value="detail.shift.summary"
          type="textarea"
          :rows="10"
          :disabled="!editable"
          placeholder="全班总体情况：在院/重点病人、特殊事件、需接班关注事项…"
        />
        <div class="save-row">
          <span v-if="detail.shift.updateTime" class="save-meta">
            上次保存 {{ formatDateTime(detail.shift.updateTime) }}
            <template v-if="detail.shift.updateName"> · {{ detail.shift.updateName }}</template>
          </span>
          <span v-else class="save-meta muted">尚未保存</span>
        </div>
        <div class="save-row">
          <span class="save-meta muted">点「确认交班」时一并保存；已接班后有修改权限可点「保存修改」。</span>
          <NButton
            v-if="detail.shift.status === 'ACCEPTED' && editable"
            size="small"
            :loading="loading"
            @click="emit('save-confirmed')"
          >
            保存修改
          </NButton>
        </div>
      </template>
    </NDrawerContent>
  </NDrawer>
</template>

<style scoped>
.save-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 8px;
  flex-wrap: wrap;
}
.save-meta {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.save-meta.muted {
  color: var(--color-text-muted);
}
</style>
