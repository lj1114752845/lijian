<script setup lang="ts">
import {
  NButton,
  NCard,
  NCheckbox,
  NCheckboxGroup,
  NDataTable,
  NEmpty,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NModal,
  NSelect,
  NSpace,
  NSwitch,
  NTabPane,
  NTabs,
  useMessage,
} from 'naive-ui'
import { watch } from 'vue'
import type { CareTplItemRow, CareTplRow } from '../api/careRules'
import { useCareTplManage } from '../composables/useCareTplManage'

const message = useMessage()
const {
  activeTab,
  uiNotice,
  loading,
  itemLoading,
  tplError,
  itemError,
  rows,
  items,
  itemsContext,
  hasSelectedTpl,
  tplSelectOptions,
  execTypeOptions,
  freqModeOptions,
  execLimitModeOptions,
  evidenceKindOptions,
  scanStepOptions,
  riskActionOptions,
  sheetActionOptions,
  riskTagOptions,
  showTpl,
  savingTpl,
  editingTpl,
  tplFormRef: careTplFormRef,
  tplForm,
  tplRules,
  showItem,
  savingItem,
  editingItemId,
  itemFormRef: careItemFormRef,
  itemForm,
  itemRules,
  tplColumns,
  itemColumns,
  loadTpls,
  loadItems,
  onTabChange,
  onTplSelectChange,
  openCreateTpl,
  openCreateItem,
  saveTpl,
  saveItem,
} = useCareTplManage()

watch(
  () => uiNotice.notice.value,
  (n) => {
    if (n) message[n.type](n.text)
  },
)

/** 供模板 NForm ref= 绑定；validate 走 composable 内同一引用 */
defineExpose({ careTplFormRef, careItemFormRef })
</script>

<template>
  <NCard :bordered="false" class="page page-fill page-fill--tabs" title="护理计划模板">
    <NTabs v-model:value="activeTab" class="tabs" @update:value="onTabChange">
      <NTabPane name="tpl" tab="模板" display-directive="show">
        <div class="tab-pane">
          <div class="toolbar">
            <div class="toolbar-left">
              <span class="muted">频次：ST 单次；国标 QD/BID/TID/QID/HS；间隔 q2h / q12h / q30m</span>
            </div>
            <NButton type="primary" @click="openCreateTpl">新建模板</NButton>
          </div>
          <div v-if="tplError" class="load-error" role="alert">
            <span>{{ tplError }}</span>
            <NButton size="small" type="primary" @click="loadTpls">重试</NButton>
          </div>
          <div v-else class="table-host">
            <NDataTable
              class="tpl-table"
              :loading="loading"
              :columns="tplColumns"
              :data="rows"
              :row-key="(row: CareTplRow) => row.code"
              flex-height
            />
          </div>
        </div>
      </NTabPane>

      <NTabPane name="items" tab="措施" display-directive="show">
        <div class="tab-pane">
          <div class="toolbar">
            <div class="toolbar-left">
              <span class="muted">模板</span>
              <NSelect
                :value="itemsContext.code || null"
                :options="tplSelectOptions"
                clearable
                filterable
                placeholder="请选择模板"
                style="width: 280px"
                @update:value="onTplSelectChange"
              />
            </div>
            <NButton type="primary" :disabled="!hasSelectedTpl" @click="openCreateItem">
              新增措施
            </NButton>
          </div>

          <NEmpty
            v-if="!hasSelectedTpl"
            class="empty"
            description="请先选择模板，或从「模板」页点击「管理措施」"
          />
          <div v-else-if="itemError" class="load-error" role="alert">
            <span>{{ itemError }}</span>
            <NButton size="small" type="primary" @click="loadItems">重试</NButton>
          </div>
          <div v-else class="table-host">
            <NDataTable
              class="items-table"
              :loading="itemLoading"
              :columns="itemColumns"
              :data="items"
              :row-key="(row: CareTplItemRow) => row.id"
              flex-height
            />
          </div>
        </div>
      </NTabPane>
    </NTabs>

    <NModal
      v-model:show="showTpl"
      preset="dialog"
      :title="editingTpl ? '编辑模板' : '新建模板'"
      positive-text="保存"
      negative-text="取消"
      :loading="savingTpl"
      @positive-click="saveTpl"
    >
      <NForm
        ref="careTplFormRef"
        :model="tplForm"
        :rules="tplRules"
        label-placement="left"
        label-width="90"
        label-align="right"
      >
        <NFormItem label="编码" path="code">
          <NInput v-model:value="tplForm.code" :disabled="!!editingTpl" placeholder="如 FALL_CARE" />
        </NFormItem>
        <NFormItem label="名称" path="name">
          <NInput v-model:value="tplForm.name" />
        </NFormItem>
        <NFormItem label="备注">
          <NInput v-model:value="tplForm.memo" placeholder="可选" />
        </NFormItem>
        <NFormItem label="排序">
          <NInputNumber v-model:value="tplForm.sortNo" :min="0" :step="10" class="num" />
        </NFormItem>
      </NForm>
    </NModal>

    <NModal
      v-model:show="showItem"
      preset="dialog"
      :title="editingItemId ? '编辑措施' : '新增措施'"
      positive-text="保存"
      negative-text="取消"
      :loading="savingItem"
      style="width: 640px"
      @positive-click="saveItem"
    >
      <NForm
        ref="careItemFormRef"
        :model="itemForm"
        :rules="itemRules"
        label-placement="left"
        label-width="90"
        label-align="right"
      >
        <NFormItem label="措施编码" path="itemCode">
          <NInput
            v-model:value="itemForm.itemCode"
            :disabled="!!editingItemId"
            placeholder="如 PATROL_FALL"
          />
        </NFormItem>
        <NFormItem label="名称" path="itemName">
          <NInput v-model:value="itemForm.itemName" />
        </NFormItem>
        <NFormItem label="执行类型" path="execType">
          <NSelect v-model:value="itemForm.execType" :options="execTypeOptions" />
        </NFormItem>
        <NFormItem v-if="itemForm.execType === 'sheet'" label="文书码">
          <NInput v-model:value="itemForm.execRef" placeholder="如 RISK_FALL / SKIN_TEST" />
        </NFormItem>
        <NFormItem v-if="itemForm.execType === 'sheet'" label="文书动作">
          <NSelect v-model:value="itemForm.execAction" :options="sheetActionOptions" clearable />
        </NFormItem>
        <NFormItem v-if="itemForm.execType === 'risk_tag'" label="风险标">
          <NSelect
            v-model:value="itemForm.execRef"
            :options="riskTagOptions"
            filterable
            clearable
            placeholder="从元数据 RISK_TAG 选择"
          />
        </NFormItem>
        <NFormItem v-if="itemForm.execType === 'risk_tag'" label="标动作">
          <NSelect v-model:value="itemForm.execAction" :options="riskActionOptions" />
        </NFormItem>
        <NFormItem v-if="itemForm.execType === 'patrol'" label="频次" path="freqMode">
          <NSelect v-model:value="itemForm.freqMode" :options="freqModeOptions" />
        </NFormItem>
        <NFormItem v-if="itemForm.execType === 'patrol' && itemForm.freqMode === 'INTERVAL'" label="间隔">
          <NInput v-model:value="itemForm.freq" placeholder="QD / BID / TID / q2h / q12h / q30m / 分钟数" />
        </NFormItem>
        <NFormItem label="默认执行">
          <NSwitch v-model:value="itemForm.autoExec" />
          <span class="muted" style="margin-left: 8px">开模板时直接执行，不进勾选</span>
        </NFormItem>
        <NFormItem
          v-if="itemForm.execType === 'patrol' && itemForm.freqMode === 'INTERVAL'"
          label="累计生成"
        >
          <NSelect v-model:value="itemForm.execLimitMode" :options="execLimitModeOptions" />
        </NFormItem>
        <NFormItem
          v-if="
            itemForm.execType === 'patrol' &&
            itemForm.freqMode === 'INTERVAL' &&
            itemForm.execLimitMode === 'custom'
          "
          label="生成上限"
        >
          <NInputNumber v-model:value="itemForm.execLimitCustom" :min="1" :precision="0" class="num" />
        </NFormItem>
        <NFormItem v-if="itemForm.execType === 'patrol'" label="完成证据">
          <div>
            <NCheckboxGroup v-model:value="itemForm.evidenceKinds">
              <NSpace>
                <NCheckbox
                  v-for="opt in evidenceKindOptions"
                  :key="opt.value"
                  :value="opt.value"
                  :label="opt.label"
                />
              </NSpace>
            </NCheckboxGroup>
            <NInput
              v-if="itemForm.evidenceKinds.length"
              v-model:value="itemForm.evidenceName"
              placeholder="证据名称"
              style="margin-top: 8px; width: 240px"
            />
            <div class="muted" style="margin-top: 4px">不勾选则完成时无需交证</div>
          </div>
        </NFormItem>
        <NFormItem v-if="itemForm.execType === 'patrol'" label="前置扫码">
          <div>
            <NCheckboxGroup v-model:value="itemForm.scanExpects">
              <NSpace>
                <NCheckbox
                  v-for="opt in scanStepOptions"
                  :key="opt.value"
                  :value="opt.value"
                  :label="opt.label"
                />
              </NSpace>
            </NCheckboxGroup>
            <div class="muted" style="margin-top: 4px">
              开任务时写入本措施快照；不勾选则完成无需扫码（不跟类型默认）
            </div>
          </div>
        </NFormItem>
        <NFormItem label="排序">
          <NInputNumber v-model:value="itemForm.sortNo" :min="0" :step="10" class="num" />
        </NFormItem>
      </NForm>
    </NModal>
  </NCard>
</template>

<style scoped>
.tabs {
  flex: 1;
  min-height: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
}

.tabs :deep(.n-tabs-nav) {
  flex-shrink: 0;
}

.tabs :deep(.n-tabs-pane-wrapper) {
  flex: 1;
  min-height: 0;
}

.tabs :deep(.n-tab-pane) {
  height: 100%;
}

.tab-pane {
  display: flex;
  flex-direction: column;
  gap: 12px;
  height: 100%;
  min-height: 0;
}

.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-shrink: 0;
}

.toolbar-left {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.muted {
  color: var(--color-text-muted);
  font-size: 13px;
}

.num {
  width: 160px;
}

.empty {
  padding: 48px 0;
}

.load-error {
  flex: 1;
  min-height: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 12px;
  padding: 48px 16px;
  color: var(--color-error);
}

.table-host {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
</style>
