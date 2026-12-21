<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { NButton, NCard, NDataTable, NSelect, useMessage } from 'naive-ui'
import type { SelectOption } from 'naive-ui'
import {
  CARE_SOURCE_TYPES,
  deleteCareRule,
  listCareRules,
  listCareTemplates,
  updateCareRuleStatus,
  type CareRuleRow,
  type CareTplLookup,
} from '../api/careRules'
import { listDeptLookups, listSheetLookups } from '../api/lookup'
import type { DeptLookup, SheetLookup } from '../api/lookup'
import CareRuleEditModal from '../components/careRule/CareRuleEditModal.vue'
import { buildCareRuleColumns } from '../utils/careRuleColumns'

const message = useMessage()
const loading = ref(false)
const rows = ref<CareRuleRow[]>([])
const templates = ref<CareTplLookup[]>([])
const sheets = ref<SheetLookup[]>([])
const wards = ref<DeptLookup[]>([])
/** null = 全部触发源（SHEET / TASK / HIS / HIS_OUT） */
const filterSourceType = ref<string | null>(null)

const sourceTypeOptions: SelectOption[] = CARE_SOURCE_TYPES.map((o) => ({ ...o }))

async function loadRows() {
  loading.value = true
  try {
    rows.value = await listCareRules(filterSourceType.value)
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function loadLookups() {
  try {
    const [tpls, sheetList, deptList] = await Promise.all([
      listCareTemplates(),
      listSheetLookups(),
      listDeptLookups(),
    ])
    templates.value = tpls
    sheets.value = sheetList
    wards.value = deptList.filter((d) => d.type.toUpperCase() === 'WARD')
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载字典失败')
  }
}

function onFilterSourceType(v: string | null) {
  filterSourceType.value = v
  void loadRows()
}

/* ---------- 新增 / 编辑 ---------- */

const showEdit = ref(false)
const editingRule = ref<CareRuleRow | null>(null)

function openCreate() {
  editingRule.value = null
  showEdit.value = true
}

function openEdit(row: CareRuleRow) {
  editingRule.value = row
  showEdit.value = true
}

/* ---------- 启停 / 删除 ---------- */

async function toggleStatus(row: CareRuleRow) {
  const next = row.enabled === 1 ? 0 : 1
  try {
    await updateCareRuleStatus(row.code, next)
    message.success(next === 1 ? '已启用' : '已停用')
    await loadRows()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '更新状态失败')
  }
}

async function removeRow(row: CareRuleRow) {
  try {
    await deleteCareRule(row.code)
    message.success('已删除')
    await loadRows()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '删除失败')
  }
}

/* ---------- 表格 ---------- */

const columns = computed(() =>
  buildCareRuleColumns({
    onEdit: openEdit,
    onToggleStatus: toggleStatus,
    onRemove: removeRow,
  }),
)

onMounted(async () => {
  await loadLookups()
  await loadRows()
})
</script>

<template>
  <NCard :bordered="false" class="page page-fill" title="护理计划规则">
    <template #header-extra>
      <NButton type="primary" @click="openCreate">新增规则</NButton>
    </template>

    <p class="hint">
      按触发源与优先级执行规则：文书归档、任务完成、HIS 入站/出站等。病区填
      <code>*</code> 表示全部，或填写病区码（多个用逗号分隔）。条件不满足时本规则不生效。
    </p>

    <div class="filter-bar">
      <NSelect
        :value="filterSourceType"
        :options="sourceTypeOptions"
        clearable
        placeholder="全部触发源"
        style="width: 220px"
        @update:value="onFilterSourceType"
      />
      <NButton @click="loadRows">刷新</NButton>
    </div>

    <div class="table-host">
      <NDataTable
        :loading="loading"
        :columns="columns"
        :data="rows"
        :row-key="(row: CareRuleRow) => row.code"
        :scroll-x="1260"
        flex-height
      />
    </div>

    <CareRuleEditModal
      v-model:show="showEdit"
      :rule="editingRule"
      :templates="templates"
      :sheets="sheets"
      :wards="wards"
      @saved="loadRows"
    />
  </NCard>
</template>

<style scoped>
.hint {
  margin: 0 0 12px;
  color: var(--color-text-secondary);
  font-size: 13px;
  line-height: 1.5;
}
.filter-bar {
  display: flex;
  gap: 12px;
  margin-bottom: 12px;
  align-items: center;
}
</style>
