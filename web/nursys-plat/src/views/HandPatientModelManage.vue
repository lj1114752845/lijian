<script setup lang="ts">
/**
 * 交班病人填写模型 + JSONata 匹配规则（系统平台，Tab）。
 * match 上下文：category / nurseLevel / hasDanger；空或 true 为兜底。
 */
import { computed, onMounted, ref } from 'vue'
import { NButton, NCard, NDataTable, NTabPane, NTabs, useMessage } from 'naive-ui'
import { ApiError } from '../api/http'
import { listDeptLookups, type DeptLookup } from '../api/lookup'
import {
  HAND_FIELD_OPTIONS,
  deleteHandPatientModel,
  deleteHandPatientModelRule,
  listHandPatientModels,
  listHandPatientModelRules,
  type HandPatientModel,
  type HandPatientModelRule,
} from '../api/handPatientModels'
import ModelEditModal from '../components/handPatientModel/ModelEditModal.vue'
import RuleEditModal from '../components/handPatientModel/RuleEditModal.vue'
import { buildModelColumns, buildRuleColumns } from '../utils/handPatientModelColumns'

const message = useMessage()
const activeTab = ref<'models' | 'rules'>('models')
const loadingModels = ref(false)
const loadingRules = ref(false)
const models = ref<HandPatientModel[]>([])
const rules = ref<HandPatientModelRule[]>([])
const wards = ref<DeptLookup[]>([])

const fieldLabel = (code: string) =>
  HAND_FIELD_OPTIONS.find((f) => f.value === code)?.label ?? code

async function loadModels() {
  loadingModels.value = true
  try {
    models.value = await listHandPatientModels()
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '加载模型失败')
  } finally {
    loadingModels.value = false
  }
}

async function loadRules() {
  loadingRules.value = true
  try {
    rules.value = await listHandPatientModelRules()
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '加载匹配规则失败')
  } finally {
    loadingRules.value = false
  }
}

async function loadWards() {
  try {
    const all = await listDeptLookups()
    wards.value = all.filter((d) => String(d.type).toUpperCase() === 'WARD')
  } catch {
    wards.value = []
  }
}

onMounted(async () => {
  await Promise.all([loadModels(), loadRules(), loadWards()])
})

function onTabChange(name: string | number) {
  if (name === 'rules' && !rules.value.length && !loadingRules.value) {
    void loadRules()
  }
}

async function removeModel(row: HandPatientModel) {
  try {
    await deleteHandPatientModel(row.id)
    message.success('已删除模型')
    await Promise.all([loadModels(), loadRules()])
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '删除失败')
  }
}

async function removeRule(row: HandPatientModelRule) {
  try {
    await deleteHandPatientModelRule(row.id)
    message.success('已删除规则')
    await loadRules()
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '删除失败')
  }
}

/* —— 弹窗 —— */
const showModel = ref(false)
const editingModel = ref<HandPatientModel | null>(null)
const showRule = ref(false)
const editingRule = ref<HandPatientModelRule | null>(null)

function openCreateModel() {
  editingModel.value = null
  showModel.value = true
}

function openEditModel(row: HandPatientModel) {
  editingModel.value = row
  showModel.value = true
}

function openCreateRule() {
  editingRule.value = null
  showRule.value = true
}

function openEditRule(row: HandPatientModelRule) {
  editingRule.value = row
  showRule.value = true
}

const modelColumns = computed(() =>
  buildModelColumns({
    fieldLabel,
    onEdit: openEditModel,
    onRemove: removeModel,
  }),
)

const ruleColumns = computed(() =>
  buildRuleColumns({
    wards: wards.value,
    models: models.value,
    onEdit: openEditRule,
    onRemove: removeRule,
  }),
)
</script>

<template>
  <NCard :bordered="false" class="page page-fill page-fill--tabs" title="交班病人模型">
    <NTabs v-model:value="activeTab" class="tabs" @update:value="onTabChange">
      <NTabPane name="models" tab="填写模型" display-directive="show">
        <div class="tab-pane">
          <div class="toolbar">
            <div class="toolbar-left">
              <span class="muted">定义交班单病人行字段与默认文案</span>
            </div>
            <NButton type="primary" @click="openCreateModel">新增模型</NButton>
          </div>
          <div class="table-host">
            <NDataTable
              :loading="loadingModels"
              :columns="modelColumns"
              :data="models"
              :row-key="(r: HandPatientModel) => r.id"
              flex-height
            />
          </div>
        </div>
      </NTabPane>

      <NTabPane name="rules" tab="匹配规则" display-directive="show">
        <div class="tab-pane">
          <div class="toolbar">
            <div class="toolbar-left">
              <span class="muted">
                JSONata 匹配病人就诊快照；priority 越大越优先；true 为兜底
              </span>
            </div>
            <NButton type="primary" :disabled="!models.length" @click="openCreateRule">
              新增规则
            </NButton>
          </div>
          <div class="table-host">
            <NDataTable
              :loading="loadingRules"
              :columns="ruleColumns"
              :data="rules"
              :row-key="(r: HandPatientModelRule) => r.id"
              flex-height
            />
          </div>
        </div>
      </NTabPane>
    </NTabs>

    <ModelEditModal v-model:show="showModel" :model="editingModel" @saved="loadModels" />
    <RuleEditModal
      v-model:show="showRule"
      :rule="editingRule"
      :models="models"
      :wards="wards"
      @saved="loadRules"
    />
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
  color: var(--n-text-color-3);
  font-size: 13px;
}

.table-host {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
</style>
