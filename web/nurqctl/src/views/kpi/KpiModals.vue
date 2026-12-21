<script setup lang="ts">
import {
  NButton,
  NCheckbox,
  NCheckboxGroup,
  NDataTable,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NModal,
  NSelect,
  NSpace,
  NTag,
  type DataTableColumns,
  type SelectOption,
} from 'naive-ui'
import type {
  QcKpiIndicator,
  QcKpiPeriod,
  QcKpiPeriodType,
  QcKpiValue,
} from '../../api/kpi'
import { periodTypeOptions } from './periodKeys'

defineProps<{
  ensureShow: boolean
  ensuring: boolean
  ensureForm: {
    periodType: QcKpiPeriodType
    periodKey: string
    wardCode: string | null
    indicatorCodes: string[]
  }
  periodKeyOptions: SelectOption[]
  wardOptions: SelectOption[]
  indicators: QcKpiIndicator[]
  detailShow: boolean
  detail: QcKpiPeriod | null
  detailLoading: boolean
  valueColumns: DataTableColumns<QcKpiValue>
  valuePagination: object
  adjustShow: boolean
  adjusting: boolean
  adjustForm: {
    indicatorName: string
    numerator: number
    denominator: number
    note: string
  }
  targetShow: boolean
  targetSaving: boolean
  targetForm: {
    indicatorCode: string
    wardCode: string | null
    targetValue: number
    remark: string
  }
  indicatorOptions: SelectOption[]
}>()

const emit = defineEmits<{
  'update:ensureShow': [v: boolean]
  'update:detailShow': [v: boolean]
  'update:adjustShow': [v: boolean]
  'update:targetShow': [v: boolean]
  ensureTypeChange: [type: QcKpiPeriodType]
  ensure: []
  recalc: []
  confirm: []
  reopen: []
  adjust: []
  saveTarget: []
}>()
</script>

<template>
  <NModal
    :show="ensureShow"
    preset="card"
    title="生成核算"
    style="width: 520px"
    @update:show="(v: boolean) => emit('update:ensureShow', v)"
  >
    <NForm label-placement="left" label-width="80">
      <NFormItem label="粒度">
        <NSelect
          :value="ensureForm.periodType"
          :options="periodTypeOptions"
          @update:value="(v: QcKpiPeriodType) => emit('ensureTypeChange', v)"
        />
      </NFormItem>
      <NFormItem label="周期">
        <NSelect v-model:value="ensureForm.periodKey" :options="periodKeyOptions" filterable tag />
      </NFormItem>
      <NFormItem label="病区">
        <NSelect
          v-model:value="ensureForm.wardCode"
          :options="wardOptions"
          filterable
          placeholder="选择病区"
        />
      </NFormItem>
      <NFormItem label="指标">
        <NCheckboxGroup v-model:value="ensureForm.indicatorCodes">
          <NSpace vertical :size="4">
            <NCheckbox
              v-for="ind in indicators"
              :key="ind.code"
              :value="ind.code"
              :label="`${ind.label}（${ind.code}）`"
            />
          </NSpace>
        </NCheckboxGroup>
      </NFormItem>
    </NForm>
    <template #footer>
      <NSpace justify="end">
        <NButton @click="emit('update:ensureShow', false)">取消</NButton>
        <NButton type="primary" :loading="ensuring" @click="emit('ensure')">核算</NButton>
      </NSpace>
    </template>
  </NModal>

  <NModal
    :show="detailShow"
    preset="card"
    :title="
      detail
        ? `${detail.periodTypeLabel} ${detail.periodKey} · ${detail.wardName || detail.wardCode}`
        : '指标详情'
    "
    style="width: min(920px, 96vw)"
    @update:show="(v: boolean) => emit('update:detailShow', v)"
  >
    <template v-if="detail" #header-extra>
      <NSpace :size="8">
        <template v-if="detail.status === 'DRAFT'">
          <NButton size="small" @click="emit('recalc')">重新核算</NButton>
          <NButton size="small" type="primary" @click="emit('confirm')">确认发布</NButton>
        </template>
        <NButton
          v-else-if="detail.status === 'CONFIRMED'"
          size="small"
          @click="emit('reopen')"
        >
          重开
        </NButton>
      </NSpace>
    </template>
    <NSpace v-if="detail" vertical :size="12">
      <NSpace align="center" :size="8">
        <NTag :type="detail.status === 'CONFIRMED' ? 'success' : 'warning'" size="small">
          {{ detail.statusLabel }}
        </NTag>
        <span>{{ detail.rangeFrom }} ~ {{ detail.rangeTo }}（半开）</span>
        <span>指标 {{ detail.valueCount ?? detail.values.length }}</span>
        <span v-if="detail.confirmedName">确认：{{ detail.confirmedName }}</span>
      </NSpace>
      <NDataTable
        :loading="detailLoading"
        :columns="valueColumns"
        :data="detail.values"
        :row-key="(r: QcKpiValue) => r.id"
        size="small"
        :max-height="420"
        :pagination="valuePagination"
      />
      <p class="modal-hint">
        对齐国卫办医函〔2020〕654 号方向；NQI_08 分母=期初在院+新入院；NQI_09 仍用床日、NQI_06
        用高危在监代理；目标 0（NQI_AE）表示有件即超标。迎检勿直接当国标上报。详见各指标 note。
      </p>
    </NSpace>
  </NModal>

  <NModal
    :show="adjustShow"
    preset="card"
    title="手工调整"
    style="width: 420px"
    @update:show="(v: boolean) => emit('update:adjustShow', v)"
  >
    <NForm label-placement="left" label-width="80">
      <NFormItem label="指标">{{ adjustForm.indicatorName }}</NFormItem>
      <NFormItem label="分子">
        <NInputNumber v-model:value="adjustForm.numerator" :min="0" style="width: 100%" />
      </NFormItem>
      <NFormItem label="分母">
        <NInputNumber v-model:value="adjustForm.denominator" :min="0" style="width: 100%" />
      </NFormItem>
      <NFormItem label="说明">
        <NInput v-model:value="adjustForm.note" type="textarea" :rows="2" />
      </NFormItem>
    </NForm>
    <template #footer>
      <NSpace justify="end">
        <NButton @click="emit('update:adjustShow', false)">取消</NButton>
        <NButton type="primary" :loading="adjusting" @click="emit('adjust')">保存</NButton>
      </NSpace>
    </template>
  </NModal>

  <NModal
    :show="targetShow"
    preset="card"
    title="目标阈值"
    style="width: 440px"
    @update:show="(v: boolean) => emit('update:targetShow', v)"
  >
    <NForm label-placement="left" label-width="80">
      <NFormItem label="指标">
        <NSelect v-model:value="targetForm.indicatorCode" :options="indicatorOptions" />
      </NFormItem>
      <NFormItem label="病区">
        <NSelect
          v-model:value="targetForm.wardCode"
          :options="wardOptions"
          clearable
          filterable
          placeholder="空=全院默认"
        />
      </NFormItem>
      <NFormItem label="目标值">
        <NInputNumber v-model:value="targetForm.targetValue" :min="0" style="width: 100%" />
      </NFormItem>
      <NFormItem label="说明">
        <NInput v-model:value="targetForm.remark" type="textarea" :rows="2" />
      </NFormItem>
    </NForm>
    <template #footer>
      <NSpace justify="end">
        <NButton @click="emit('update:targetShow', false)">取消</NButton>
        <NButton type="primary" :loading="targetSaving" @click="emit('saveTarget')">保存</NButton>
      </NSpace>
    </template>
  </NModal>
</template>

<style scoped>
.modal-hint {
  margin: 0;
  font-size: 12px;
  color: var(--n-text-color-3);
  line-height: 1.5;
}
</style>
