<script setup lang="ts">
import { computed, h, onBeforeUnmount, onMounted } from 'vue'
import {
  NButton,
  NCard,
  NCheckbox,
  NCheckboxGroup,
  NDataTable,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NModal,
  NPopconfirm,
  NScrollbar,
  NSelect,
  NSpace,
  NSwitch,
  NTag,
  NText,
} from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import type { BloodFlowStep } from '../api/bloodFlow'
import { useBloodFlowConfig } from './useBloodFlowConfig'

const {
  loading,
  rows,
  show,
  saving,
  stepSaving,
  form,
  isIntervalStep,
  isRecordStep,
  isSheetStep,
  stageOptions,
  currentVersion,
  typeOptions,
  SCAN_OPTIONS,
  load,
  toggleStepWriteback,
  openCreate,
  openEdit,
  submit,
  deleteTarget,
  deleteCountdown,
  startDeleteCountdown,
  confirmDelete,
  clearDeleteCountdown,
} = useBloodFlowConfig()

const columns = computed<DataTableColumns<BloodFlowStep>>(() => [
  { title: '动作', key: 'action', width: 120 },
  { title: '名称', key: 'actionName', width: 150 },
  {
    title: '类型',
    key: 'stepType',
    width: 140,
    render: (row) => {
      const base =
        row.stepType === 'RECORD' ? '文书' : row.stepType === 'TOUR' ? '巡视' : '执行'
      return h(
        NTag,
        {
          size: 'small',
          type: row.isEntry ? 'error' : row.stepType === 'RECORD' ? 'warning' : row.stepType === 'TOUR' ? 'info' : 'success',
          bordered: false,
        },
        () => (row.isEntry ? `${base} · 独立入口` : base),
      )
    },
  },
  { title: '排序', key: 'sortNo', width: 70 },
  {
    title: '启用',
    key: 'enabled',
    width: 70,
    render: (row) =>
      h(
        NTag,
        { size: 'small', type: row.enabled ? 'success' : 'default', bordered: false },
        () => (row.enabled ? '启用' : '停用'),
      ),
  },
  {
    title: '节点回写 HIS',
    key: 'hisWriteback',
    width: 160,
    render: (row) =>
      h(NSpace, { size: 6, align: 'center' }, () => [
        h(NSwitch, {
          value: row.hisWriteback,
          size: 'small',
          loading: stepSaving.value === row.id,
          'onUpdate:value': (v: boolean) => void toggleStepWriteback(row, v),
        }),
        h(NText, { depth: 3, size: 'small' }, () => (row.hisWriteback ? '需 ACK' : '本地')),
      ]),
  },
  {
    title: '观察时长',
    key: 'interval',
    width: 110,
    render: (row) => {
      if (row.stepType !== 'TOUR') return '—'
      const ui = row.uiOptions ?? {}
      const raw = Number(ui.intervalMinutes)
      const minutes = Number.isFinite(raw) && raw > 0 ? raw : 15
      return `${minutes}分·${ui.enforceInterval === false ? '可提前' : '强制'}`
    },
  },
  {
    title: '操作',
    key: 'actions',
    width: 130,
    render: (row) =>
      h(NSpace, { size: 4 }, () => [
        h(NButton, { size: 'small', type: 'primary', text: true, onClick: () => openEdit(row) }, () => '编辑'),
        h(
          NPopconfirm,
          {
            show: deleteTarget.value?.id === row.id,
            positiveText:
              deleteCountdown.value > 0 ? `${deleteCountdown.value} 秒后可删除` : '删除',
            negativeText: '取消',
            positiveButtonProps: {
              size: 'small',
              type: 'error',
              disabled: deleteCountdown.value > 0,
            },
            negativeButtonProps: { size: 'small' },
            onPositiveClick: () => confirmDelete(row),
            onNegativeClick: clearDeleteCountdown,
            'onUpdate:show': (visible: boolean) => {
              if (!visible) clearDeleteCountdown()
            },
          },
          {
            trigger: () =>
              h(
                NButton,
                {
                  size: 'small',
                  type: 'error',
                  text: true,
                  onClick: () => startDeleteCountdown(row),
                },
                () => '删除',
              ),
            default: () =>
              `确定删除「${row.actionName}」？删除后不可恢复，确认按钮 3 秒后可点击。`,
          },
        ),
      ]),
  },
])

onBeforeUnmount(clearDeleteCountdown)
onMounted(async () => {
  await load()
})
</script>

<template>
  <NCard :bordered="false" class="page page-fill" title="输血流程">
    <div class="flow-config">
      <div class="section-title">流程配置 · 输血（v{{ currentVersion }}）</div>
    </div>
    <p class="hint">
      全院统一一套输血流程；执行 / 巡视 / 文书按排序线性推进，勾选「独立入口」的步骤不参与推进（由页面按钮触发，可与文书步骤组合）。
      巡视可配时长；双人核对可按步骤开启；action 即标准出站动作，HIS 编码由 adapter 转换。
      每个步骤单独控制「回写 HIS」：开启则执行前必须取得 HIS 明确 ACK，关闭则只记本地。
    </p>
    <div class="section-head">
      <div class="section-title">步骤配置 · 输血（v{{ currentVersion }}）</div>
      <NSpace>
        <NButton size="small" :loading="loading" @click="load">刷新</NButton>
        <NButton size="small" type="primary" @click="openCreate">新增步骤</NButton>
      </NSpace>
    </div>
    <div class="table-host">
      <NDataTable
        :columns="columns"
        :data="rows"
        :loading="loading"
        size="small"
        :row-key="(row: BloodFlowStep) => row.id"
        :pagination="{ pageSize: 20 }"
        flex-height
      />
    </div>
    <NModal
      v-model:show="show"
      preset="card"
      :title="form.id ? '编辑输血流程步骤' : '新增输血流程步骤'"
      style="width: 720px; max-width: 94vw"
    >
      <NScrollbar style="height: min(68vh, 620px)">
        <NForm label-placement="top">
        <div class="grid">
          <NFormItem label="类别">
            <NInput v-model:value="form.category" disabled />
          </NFormItem>
          <NFormItem label="版本">
            <NInputNumber v-model:value="form.flowVersion" :min="1" />
          </NFormItem>
          <NFormItem label="动作">
            <NInput v-model:value="form.action" placeholder="如 SPECIAL_FLUSH" />
          </NFormItem>
          <NFormItem label="动作名称">
            <NInput v-model:value="form.actionName" />
          </NFormItem>
          <NFormItem label="类型">
            <NSelect v-model:value="form.stepType" :options="typeOptions" />
          </NFormItem>
          <NFormItem label="排序">
            <NInputNumber v-model:value="form.sortNo" :min="0" />
          </NFormItem>
          <NFormItem label="节点回写 HIS">
            <NSpace align="center">
              <NSwitch v-model:value="form.hisWriteback" />
              <NText depth="3">开=执行前必须取得 HIS 明确 ACK，失败不推进；关=该节点只记本地</NText>
            </NSpace>
          </NFormItem>
          <NFormItem label="双人核对">
            <NSpace align="center">
              <NSwitch v-model:value="form.requireSecondCheck" />
              <NText depth="3">开=执行前须复核人（自动要求复核人工牌）</NText>
            </NSpace>
          </NFormItem>
          <NFormItem label="独立入口">
            <NSpace align="center">
              <NSwitch v-model:value="form.isEntry" />
              <NText depth="3">开=不进主链，由页面按钮单独触发；可与文书步骤组合</NText>
            </NSpace>
          </NFormItem>
          <NFormItem label="启用">
            <NSwitch v-model:value="form.enabled" />
          </NFormItem>
          <template v-if="isIntervalStep">
            <NFormItem label="巡视时长（分钟）">
              <NInputNumber
                v-model:value="form.intervalMinutes"
                :min="1"
                :max="1440"
                style="width: 100%"
              />
            </NFormItem>
            <NFormItem label="强制满时长">
              <NSpace align="center">
                <NSwitch v-model:value="form.enforceInterval" />
                <NText depth="3">开=未满时长不允许执行；关=可提前执行</NText>
              </NSpace>
            </NFormItem>
          </template>
          <template v-if="isSheetStep">
            <NFormItem :label="isRecordStep ? '文书编码' : '文书编码（可选）'">
              <NInput
                v-model:value="form.sheetCode"
                :placeholder="isRecordStep ? '如 TRANSFUSION_RECORD' : '如 TRANSFUSION_REACTION；留空则跳转专用页面'"
              />
            </NFormItem>
            <NFormItem label="抽数 JSONata（出站前求值）" class="full">
              <NInput
                v-model:value="form.extractJsonata"
                type="textarea"
                :autosize="{ minRows: 4, maxRows: 12 }"
                placeholder="可选。对本次归档明细求值，输出对象进入 HIS 标准消息 details；可用 Item.项码.Value/Text，如 { &quot;reactionFlag&quot;: Item.REACTION.Value, &quot;temp&quot;: Item.TEMP.Value }"
              />
            </NFormItem>
          </template>
          <NFormItem v-if="form.isEntry" label="可用阶段" class="full">
            <NSelect
              v-model:value="form.availableStages"
              multiple
              filterable
              :options="stageOptions"
              placeholder="空=不限阶段"
            />
            <NText depth="3" size="small">
              血袋当前待办步骤命中所选阶段时入口按钮才出现；选项来自当前流程已配置的主链步骤。
            </NText>
          </NFormItem>
        </div>
        <NFormItem label="扫码步骤">
          <NCheckboxGroup v-model:value="form.scanKeys">
            <NSpace>
              <NCheckbox
                v-for="opt in SCAN_OPTIONS"
                :key="opt.key"
                :value="opt.key"
                :label="opt.label"
              />
            </NSpace>
          </NCheckboxGroup>
        </NFormItem>
      </NForm>
      </NScrollbar>
      <template #footer>
        <NSpace justify="end">
          <NButton @click="show = false">取消</NButton>
          <NButton type="primary" :loading="saving" @click="submit">保存</NButton>
        </NSpace>
      </template>
    </NModal>
  </NCard>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.flow-config {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 14px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
}
.section-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.section-title {
  font-weight: 600;
}
.hint {
  margin: 0;
  color: var(--color-text-muted);
  font-size: 13px;
}
.grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 16px;
}
.grid :deep(.full) {
  grid-column: 1 / -1;
}
</style>
