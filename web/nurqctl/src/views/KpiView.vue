<script setup lang="ts">
import { NButton, NDataTable, NSelect } from 'naive-ui'
import type { QcKpiIndicator, QcKpiPeriod, QcKpiTarget } from '../api/kpi'
import { useKpiPage } from './kpi/useKpiPage'
import { periodTypeOptions } from './kpi/periodKeys'
import KpiModals from './kpi/KpiModals.vue'

const {
  tab,
  loading,
  periods,
  targets,
  indicators,
  formulaRows,
  wardOptions,
  periodPagination,
  targetPagination,
  formulaPagination,
  valuePagination,
  filterType,
  filterKey,
  ensureShow,
  ensuring,
  ensureForm,
  detailShow,
  detail,
  detailLoading,
  adjustShow,
  adjusting,
  adjustForm,
  targetShow,
  targetSaving,
  targetForm,
  periodKeyOptions,
  filterKeyOptions,
  indicatorOptions,
  periodColumns,
  valueColumns,
  targetColumns,
  formulaColumns,
  setTab,
  loadPeriods,
  loadTargets,
  loadFormulas,
  openEnsure,
  onEnsureTypeChange,
  onEnsure,
  onRecalc,
  onConfirm,
  onReopen,
  onAdjust,
  openTarget,
  onSaveTarget,
  onFilterTypeChange,
} = useKpiPage()
</script>

<template>
  <div class="page">
    <div class="toolbar">
      <div class="toolbar-left">
        <div class="title">质量指标</div>
        <div class="seg" role="tablist" aria-label="视图">
          <button
            type="button"
            role="tab"
            class="seg-btn"
            :class="{ active: tab === 'periods' }"
            :aria-selected="tab === 'periods'"
            @click="void setTab('periods')"
          >
            核算周期
          </button>
          <button
            type="button"
            role="tab"
            class="seg-btn"
            :class="{ active: tab === 'targets' }"
            :aria-selected="tab === 'targets'"
            @click="void setTab('targets')"
          >
            目标阈值
          </button>
          <button
            type="button"
            role="tab"
            class="seg-btn"
            :class="{ active: tab === 'formulas' }"
            :aria-selected="tab === 'formulas'"
            @click="void setTab('formulas')"
          >
            指标公式
          </button>
        </div>
      </div>
      <div class="toolbar-right">
        <template v-if="tab === 'periods'">
          <NSelect
            v-model:value="filterType"
            :options="periodTypeOptions"
            clearable
            placeholder="粒度"
            style="width: 110px"
            size="small"
            @update:value="onFilterTypeChange"
          />
          <NSelect
            v-model:value="filterKey"
            :options="filterKeyOptions"
            clearable
            :disabled="!filterType"
            placeholder="周期"
            style="width: 140px"
            size="small"
            @update:value="loadPeriods"
          />
          <NButton size="small" type="primary" @click="openEnsure">生成核算</NButton>
          <NButton size="small" :loading="loading" @click="loadPeriods">刷新</NButton>
        </template>
        <template v-else-if="tab === 'targets'">
          <NButton size="small" type="primary" @click="openTarget()">新增/覆盖目标</NButton>
          <NButton size="small" :loading="loading" @click="loadTargets">刷新</NButton>
        </template>
        <template v-else>
          <NButton size="small" :loading="loading" @click="loadFormulas">刷新</NButton>
        </template>
      </div>
    </div>
    <p class="page-hint">
      <template v-if="tab === 'formulas'">
        只读查看指标码、核算过程与口径说明（含停用）。增删改请到系统平台「质量指标公式」；改过程后执行
        installQcKpiProcedures，草稿周期再核算。
      </template>
      <template v-else>
        按病区与周期粒度（周/月/季/年）核算跌倒/压疮等指标并可勾选指标子集；确认发布后护理端「指标关注」可见超标项。公式口径见「指标公式」页签（只读），维护在系统平台。
      </template>
    </p>
    <div class="body">
      <div class="table-host">
        <NDataTable
          v-if="tab === 'periods'"
          :loading="loading"
          :columns="periodColumns"
          :data="periods"
          :row-key="(r: QcKpiPeriod) => r.id"
          :bordered="false"
          size="small"
          flex-height
          :pagination="periodPagination"
        />
        <NDataTable
          v-else-if="tab === 'targets'"
          :loading="loading"
          :columns="targetColumns"
          :data="targets"
          :row-key="(r: QcKpiTarget) => r.id"
          :bordered="false"
          size="small"
          flex-height
          :pagination="targetPagination"
        />
        <NDataTable
          v-else
          :loading="loading"
          :columns="formulaColumns"
          :data="formulaRows"
          :row-key="(r: QcKpiIndicator) => r.code"
          :bordered="false"
          size="small"
          flex-height
          :pagination="formulaPagination"
        />
      </div>
    </div>

    <KpiModals
      v-model:ensure-show="ensureShow"
      v-model:detail-show="detailShow"
      v-model:adjust-show="adjustShow"
      v-model:target-show="targetShow"
      :ensuring="ensuring"
      :ensure-form="ensureForm"
      :period-key-options="periodKeyOptions"
      :ward-options="wardOptions"
      :indicators="indicators"
      :detail="detail"
      :detail-loading="detailLoading"
      :value-columns="valueColumns"
      :value-pagination="valuePagination"
      :adjusting="adjusting"
      :adjust-form="adjustForm"
      :target-saving="targetSaving"
      :target-form="targetForm"
      :indicator-options="indicatorOptions"
      @ensure-type-change="onEnsureTypeChange"
      @ensure="onEnsure"
      @recalc="onRecalc"
      @confirm="onConfirm"
      @reopen="onReopen"
      @adjust="onAdjust"
      @save-target="onSaveTarget"
    />
  </div>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  flex: 1 1 auto;
  min-height: 0;
  min-width: 0;
  height: 100%;
  width: 100%;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  overflow: hidden;
  background: var(--color-surface);
}

.toolbar {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 48px;
  padding: 0 16px;
  border-bottom: 1px solid var(--color-border);
  flex-wrap: wrap;
}

.toolbar-left {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  min-width: 0;
}

.title {
  font-size: 14px;
  font-weight: 700;
  color: var(--color-text);
  flex-shrink: 0;
}

.seg {
  display: inline-flex;
  padding: 3px;
  border-radius: 8px;
  background: var(--mix-color-text-6-color-surface);
  gap: 2px;
}

.seg-btn {
  border: none;
  background: transparent;
  padding: 4px 12px;
  border-radius: 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--color-text-muted);
  cursor: pointer;
  line-height: 1.4;
}

.seg-btn.active {
  background: var(--color-surface);
  color: var(--color-primary);
  box-shadow: 0 0 0 1px rgba(var(--color-primary-rgb), 0.28);
}

.toolbar-right {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-left: auto;
  flex-wrap: wrap;
}

.page-hint {
  flex-shrink: 0;
  margin: 0;
  padding: 8px 16px;
  font-size: 12px;
  color: var(--color-text-muted);
  border-bottom: 1px solid var(--color-border);
}

.body {
  flex: 1 1 auto;
  min-height: 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  padding: 0;
}

.table-host {
  flex: 1 1 auto;
  min-height: 0;
  height: 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
  padding: 12px 16px 16px;
  box-sizing: border-box;
  overflow: hidden;
}

.table-host > .n-data-table {
  flex: 1;
  min-width: 0;
  height: 100%;
}
</style>
