<script setup lang="ts">
import {
  NButton,
  NDescriptions,
  NDescriptionsItem,
  NForm,
  NFormItem,
  NInput,
  NSelect,
  NSpace,
} from 'naive-ui'
import {
  RESPONSIBILITY_OPTIONS,
  type AdverseEvent,
  type AdverseFishbone,
  type AdverseFishboneCategory,
} from '../../api/adverse'
import AdverseFishboneDiagram from '../AdverseFishbone.vue'

defineProps<{
  row: AdverseEvent
  canHandle: boolean
  saving: boolean
  rcaForm: {
    reviewSummary: string
    directCause: string
    rootCause: string
    responsibility: string | null
    fishbone: AdverseFishbone
  }
  fishboneCategories: AdverseFishboneCategory[]
  causePresets: AdverseFishbone
  emptyFishbone: (codes?: string[]) => AdverseFishbone
  formatTime: (v: string | null | undefined) => string
}>()

const emit = defineEmits<{
  saveRca: [finalize: boolean]
  fillRootCause: []
  return: []
}>()
</script>

<template>
  <!-- RCA：分析可编；整改/追踪/结案及已定稿一律只读保留鱼骨 -->
  <div v-if="row.status === 'ANALYZING' || row.rca" class="section">
    <h2>分析与 RCA</h2>
    <p class="fishbone-hint">
      鱼骨图为根因分析产物，定稿后在整改、追踪、结案阶段仍可查阅。
    </p>
    <template v-if="canHandle && row.status === 'ANALYZING' && !row.rca?.finalized">
      <AdverseFishboneDiagram
        v-model="rcaForm.fishbone"
        :categories="fishboneCategories"
        :presets="causePresets"
        :problem-label="row.title || '问题'"
      />
      <NForm
        label-placement="left"
        label-width="96"
        require-mark-placement="right"
        style="margin-top: 12px"
      >
        <NFormItem label="复核说明">
          <NInput v-model:value="rcaForm.reviewSummary" type="textarea" :rows="2" />
        </NFormItem>
        <NFormItem label="直接原因" required>
          <NInput
            v-model:value="rcaForm.directCause"
            type="textarea"
            :rows="2"
            placeholder="定稿必填"
          />
        </NFormItem>
        <NFormItem label="根本原因" required>
          <div class="root-cause-block">
            <NInput
              v-model:value="rcaForm.rootCause"
              type="textarea"
              :rows="3"
              placeholder="定稿必填，可从鱼骨汇总"
            />
            <NButton size="small" quaternary type="primary" @click="emit('fillRootCause')">
              从鱼骨汇总到根本原因
            </NButton>
          </div>
        </NFormItem>
        <NFormItem label="责任归属">
          <NSelect
            v-model:value="rcaForm.responsibility"
            :options="RESPONSIBILITY_OPTIONS"
            clearable
            style="width: 200px"
          />
        </NFormItem>
        <NSpace justify="end">
          <NButton :loading="saving" @click="emit('saveRca', false)">保存草稿</NButton>
          <NButton type="primary" :loading="saving" @click="emit('saveRca', true)">
            定稿进入整改
          </NButton>
          <NButton type="warning" :loading="saving" @click="emit('return')">退回</NButton>
        </NSpace>
      </NForm>
    </template>
    <template v-else-if="row.rca">
      <AdverseFishboneDiagram
        :model-value="{
          ...emptyFishbone(fishboneCategories.map((c) => c.code)),
          ...(row.rca.fishbone || {}),
        }"
        :categories="fishboneCategories"
        :problem-label="row.title || '问题'"
        readonly
      />
      <NDescriptions
        label-placement="left"
        :column="1"
        bordered
        size="small"
        style="margin-top: 12px"
      >
        <NDescriptionsItem label="复核说明">
          {{ row.rca.reviewSummary || '—' }}
        </NDescriptionsItem>
        <NDescriptionsItem label="直接原因">{{ row.rca.directCause || '—' }}</NDescriptionsItem>
        <NDescriptionsItem label="根本原因">{{ row.rca.rootCause || '—' }}</NDescriptionsItem>
        <NDescriptionsItem label="责任归属">
          {{ row.rca.responsibilityLabel || '—' }}
        </NDescriptionsItem>
        <NDescriptionsItem label="分析人">
          <template v-if="row.rca.analystName">
            {{ row.rca.analystName }} · {{ formatTime(row.rca.analyzedAt) }}
          </template>
          <template v-else>—</template>
        </NDescriptionsItem>
      </NDescriptions>
    </template>
  </div>
</template>

<style scoped>
.fishbone-hint {
  margin: 0 0 10px;
  font-size: 12px;
  color: var(--color-text-muted);
}

.root-cause-block {
  display: flex;
  flex-direction: column;
  gap: 6px;
  width: 100%;
}

.section {
  margin-top: 20px;
}

.section h2 {
  margin: 0 0 12px;
  font-size: 16px;
}
</style>
