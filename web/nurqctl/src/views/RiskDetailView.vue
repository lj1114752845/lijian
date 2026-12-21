<script setup lang="ts">
import { watch } from 'vue'
import {
  NButton,
  NCard,
  NCheckbox,
  NCheckboxGroup,
  NDatePicker,
  NDescriptions,
  NDescriptionsItem,
  NForm,
  NFormItem,
  NInput,
  NModal,
  NRadio,
  NRadioGroup,
  NSelect,
  NSpace,
  NTag,
  useMessage,
} from 'naive-ui'
import { CLEAR_REASON_OPTIONS } from '../api/risk'
import { useRiskDetail } from '../composables/useRiskDetail'
import { QC_WORK_STATUS, qcWorkStatusType } from '../utils/qcWorkStatus'

const message = useMessage()
const {
  router,
  uiNotice,
  loading,
  saving,
  detail,
  userOptions,
  tplItems,
  measureShow,
  addMode,
  measureForm,
  selectedTplHasEvidence,
  clearShow,
  clearForm,
  tplOptions,
  isActive,
  openMeasureCount,
  canClear,
  measureFilter,
  measureFilterOptions,
  measures,
  clinicalMeasures,
  EVIDENCE_PART_OPTIONS,
  statusType,
  levelType,
  formatTime,
  patientLabel,
  measureMeta,
  measureStatusLabel,
  clinicalMeta,
  onCancelClinical,
  openAddMeasure,
  onAddMeasure,
  onDeleteMeasure,
  openClear,
  onClear,
  onCancel,
} = useRiskDetail()

watch(
  () => uiNotice.notice.value,
  (n) => {
    if (n) message[n.type](n.text)
  },
)
</script>

<template>
  <div class="page">
    <NCard :bordered="false" class="card" :loading="loading">
      <template #header>
        <div class="head">
          <NButton text type="primary" @click="router.push('/risk')">← 返回列表</NButton>
          <div v-if="detail" class="title-row">
            <h1>{{ detail.riskName || detail.riskCode }}</h1>
            <NTag size="small" :type="statusType(detail.status)" :bordered="false">
              {{ detail.statusLabel }}
            </NTag>
            <NTag size="small" :type="levelType(detail.riskLevel)" :bordered="false">
              {{ detail.riskLevelLabel }}
            </NTag>
            <NTag
              v-if="(detail.reopenCount ?? 0) > 0"
              size="small"
              type="info"
              :bordered="false"
            >
              再入监×{{ detail.reopenCount }}
            </NTag>
          </div>
          <div v-if="detail" class="sub">
            {{ detail.caseNo }} · {{ detail.sourceLabel }}
            <template v-if="detail.wardCode"> · {{ detail.wardCode }}</template>
          </div>
        </div>
      </template>

      <template v-if="detail">
        <NDescriptions label-placement="left" :column="2" bordered size="small">
          <NDescriptionsItem label="患者">{{ patientLabel(detail) }}</NDescriptionsItem>
          <NDescriptionsItem label="诊疗号">{{ detail.cureNo || '—' }}</NDescriptionsItem>
          <NDescriptionsItem label="病区">{{ detail.wardCode || '—' }}</NDescriptionsItem>
          <NDescriptionsItem label="风险编码">{{ detail.riskCode }}</NDescriptionsItem>
          <NDescriptionsItem label="责任护">
            <template v-if="detail.ownerName">
              {{ detail.ownerName }}
              <template v-if="detail.ownerEmpNo">（{{ detail.ownerEmpNo }}）</template>
            </template>
            <template v-else>—</template>
          </NDescriptionsItem>
          <NDescriptionsItem label="入册时间">{{ formatTime(detail.enrolledAt) }}</NDescriptionsItem>
          <NDescriptionsItem label="转归时间">{{ formatTime(detail.clearedAt) }}</NDescriptionsItem>
          <NDescriptionsItem label="再入监次数">
            {{ detail.reopenCount && detail.reopenCount > 0 ? detail.reopenCount : '—' }}
          </NDescriptionsItem>
          <NDescriptionsItem label="最近再入监">
            {{ formatTime(detail.lastReopenedAt ?? null) }}
          </NDescriptionsItem>
          <NDescriptionsItem v-if="detail.clearReasonLabel" label="转归原因" :span="2">
            {{ detail.clearReasonLabel }}
            <template v-if="detail.clearNote"> · {{ detail.clearNote }}</template>
          </NDescriptionsItem>
          <NDescriptionsItem v-if="detail.remark" label="备注" :span="2">
            {{ detail.remark }}
          </NDescriptionsItem>
        </NDescriptions>

        <div class="measure-filter">
          <span>措施筛选</span>
          <NSelect
            v-model:value="measureFilter"
            :options="measureFilterOptions"
            size="small"
            style="width: 180px"
          />
        </div>

        <div class="section">
          <h2>临床已开措施</h2>
          <p class="section-hint">
            含评估默认打标、护士勾选/复评重开的护理计划项及质控加码定时项，展示全部历史。默认只读；非默认且未执行可取消。
          </p>
          <div v-if="!clinicalMeasures.length" class="action-empty">当前筛选下暂无临床措施</div>
          <article v-for="m in clinicalMeasures" :key="m.itemId" class="measure">
            <header class="measure-head">
              <div class="measure-title">
                <div class="measure-content">{{ m.itemName }}</div>
                <div class="measure-meta">{{ clinicalMeta(m) }}</div>
              </div>
              <div class="measure-ops">
                <NTag
                  v-if="m.defaultMeasure"
                  size="small"
                  type="info"
                  :bordered="false"
                >
                  默认
                </NTag>
                <NTag
                  size="small"
                  :type="m.status !== 1 ? 'default' : m.executed ? 'success' : 'warning'"
                  :bordered="false"
                >
                  {{ m.statusLabel }}
                </NTag>
                <NButton
                  v-if="m.canCancel"
                  size="tiny"
                  secondary
                  type="error"
                  @click="onCancelClinical(m)"
                >
                  取消
                </NButton>
              </div>
            </header>
          </article>
        </div>

        <div class="section">
          <div class="section-head">
            <h2>加码措施</h2>
            <NButton v-if="isActive" size="small" type="primary" @click="openAddMeasure">
              追加措施
            </NButton>
          </div>
          <p class="section-hint">
            质控在监追加，展示全部历史。一次性 → 高危待办；带频次 → 开到护理计划（上方「临床已开」同步可见，不阻塞转归）。
          </p>
          <p v-if="isActive && openMeasureCount > 0" class="section-hint warn">
            还有 {{ openMeasureCount }} 条待办：须由责任人在护理端完成，或此处删除后才能转归。
          </p>
          <div v-if="!measures.length" class="action-empty">当前筛选下暂无加码措施</div>
          <article v-for="m in measures" :key="m.id" class="measure">
            <header class="measure-head">
              <div class="measure-title">
                <div class="measure-content">{{ m.content }}</div>
                <div class="measure-meta">{{ measureMeta(m) }}</div>
                <div v-if="m.doneNote && (m.status === QC_WORK_STATUS.DONE || m.status === QC_WORK_STATUS.CANCELLED)" class="measure-note">
                  {{ m.status === QC_WORK_STATUS.CANCELLED ? '取消说明' : '完成说明' }}：{{ m.doneNote }}
                </div>
              </div>
              <div class="measure-ops">
                <NTag
                  size="small"
                  :type="qcWorkStatusType(m.status)"
                  :bordered="false"
                >
                  {{ measureStatusLabel(m) }}
                </NTag>
                <template v-if="isActive && m.status === QC_WORK_STATUS.PENDING">
                  <NButton size="tiny" secondary type="error" @click="onDeleteMeasure(m)">
                    删除
                  </NButton>
                </template>
              </div>
            </header>
          </article>
        </div>

        <div v-if="isActive" class="actions">
          <NSpace justify="end">
            <NButton @click="onCancel">取消个案</NButton>
            <NButton type="primary" :disabled="!canClear" @click="openClear">
              转归{{ openMeasureCount > 0 ? `（待办${openMeasureCount}）` : '' }}
            </NButton>
          </NSpace>
        </div>
      </template>
    </NCard>

    <NModal v-model:show="measureShow" preset="card" title="追加措施" style="width: 520px">
      <NForm label-placement="left" label-width="88">
        <NFormItem label="方式">
          <NRadioGroup v-model:value="addMode">
            <NRadio value="tpl" :disabled="tplItems.length === 0">从护理模板</NRadio>
            <NRadio value="custom">自定义一次性</NRadio>
          </NRadioGroup>
        </NFormItem>
        <template v-if="addMode === 'tpl'">
          <NFormItem label="措施" required>
            <NSelect
              v-model:value="measureForm.tplKey"
              :options="tplOptions"
              filterable
              placeholder="选择可触发措施"
            />
          </NFormItem>
          <p class="hint">一次性 → 高危待办；带频次 → 开到护理计划（关停随计划）。</p>
          <p v-if="selectedTplHasEvidence" class="hint">该模板项已配置完成证据，护理端完成时须交证。</p>
        </template>
        <template v-else>
          <NFormItem label="内容" required>
            <NInput
              v-model:value="measureForm.content"
              type="textarea"
              :rows="3"
              placeholder="自定义一次性待办，不定时滚动"
            />
          </NFormItem>
          <NFormItem label="完成日">
            <NDatePicker v-model:value="measureForm.dueDate" type="date" clearable style="width: 100%" />
          </NFormItem>
          <NFormItem label="证据名称">
            <NInput v-model:value="measureForm.evidenceName" placeholder="完成证据（可选）" maxlength="100" />
          </NFormItem>
          <NFormItem label="完成证据">
            <NCheckboxGroup v-model:value="measureForm.evidenceParts">
              <NSpace>
                <NCheckbox
                  v-for="p in EVIDENCE_PART_OPTIONS"
                  :key="p.value"
                  :value="p.value"
                  :label="p.label"
                />
              </NSpace>
            </NCheckboxGroup>
          </NFormItem>
          <p class="hint">不勾选则护理端一键完成；勾选后须按项交证。</p>
        </template>
        <NFormItem label="责任人">
          <NSelect
            v-model:value="measureForm.ownerEmpNo"
            :options="userOptions"
            filterable
            clearable
            :consistent-menu-width="false"
            placeholder="姓名（角色）"
          />
        </NFormItem>
      </NForm>
      <template #footer>
        <NSpace justify="end">
          <NButton @click="measureShow = false">取消</NButton>
          <NButton type="primary" :loading="saving" @click="onAddMeasure">确定</NButton>
        </NSpace>
      </template>
    </NModal>

    <NModal v-model:show="clearShow" preset="card" title="转归" style="width: 440px">
      <NForm label-placement="left" label-width="72">
        <NFormItem label="原因" required>
          <NSelect v-model:value="clearForm.clearReason" :options="CLEAR_REASON_OPTIONS" />
        </NFormItem>
        <NFormItem label="说明">
          <NInput v-model:value="clearForm.clearNote" type="textarea" :rows="2" />
        </NFormItem>
      </NForm>
      <p class="hint">须先由责任人完成或质控删除全部 OPEN 措施（护理计划定时任务不阻塞转归）。</p>
      <template #footer>
        <NSpace justify="end">
          <NButton @click="clearShow = false">取消</NButton>
          <NButton type="primary" :loading="saving" @click="onClear">确认转归</NButton>
        </NSpace>
      </template>
    </NModal>
  </div>
</template>

<style scoped>
.page {
  width: 100%;
}

.card {
  border-radius: 12px;
  box-shadow: 0 8px 20px var(--card-shadow);
}

.head {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.title-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.title-row h1 {
  margin: 0;
  font-size: 20px;
  font-weight: 800;
}

.sub {
  color: var(--color-text-muted);
  font-size: 13px;
  font-weight: 600;
}

.measure-filter {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 16px;
  color: var(--color-text-secondary);
  font-size: 13px;
}

.section {
  margin-top: 20px;
}

.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 4px;
}

.section h2 {
  margin: 0;
  font-size: 16px;
  font-weight: 700;
}

.section-hint {
  margin: 0 0 12px;
  color: var(--color-text-secondary);
  font-size: 13px;
  line-height: 1.5;
}

.section-hint.warn {
  color: var(--color-error);
}

.action-empty {
  color: var(--color-text-muted);
  font-size: 13px;
  margin-bottom: 8px;
}

.measure {
  border: 1px solid var(--color-border);
  border-radius: 8px;
  padding: 10px 12px 8px;
  margin-bottom: 10px;
}

.measure-head {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.measure-title {
  flex: 1;
  min-width: 0;
}

.measure-content {
  font-size: 14px;
  font-weight: 700;
  overflow-wrap: anywhere;
}

.measure-meta {
  margin-top: 2px;
  color: var(--color-text-muted);
  font-size: 12px;
}

.measure-note {
  margin-top: 4px;
  color: var(--color-text-secondary);
  font-size: 12px;
  line-height: 1.45;
}

.measure-ops {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.actions {
  margin-top: 18px;
  display: flex;
  justify-content: flex-end;
}

.hint {
  margin: 8px 0 0;
  font-size: 12px;
  color: var(--color-text-muted);
}
</style>
