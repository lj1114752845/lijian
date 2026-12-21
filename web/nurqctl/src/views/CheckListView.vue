<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  NButton,
  NDataTable,
  NDrawer,
  NDrawerContent,
  NSelect,
  NTabPane,
  NTabs,
  useDialog,
  useMessage,
} from 'naive-ui'
import type { DataTableColumns, SelectOption } from 'naive-ui'
import ChecklistEditView from './ChecklistEditView.vue'
import CheckAssigneeTplModals from '../components/check/CheckAssigneeTplModals.vue'
import CheckPlanCreateModal from '../components/check/CheckPlanCreateModal.vue'
import CheckPlanGroupsPane from '../components/check/CheckPlanGroupsPane.vue'
import CheckPlanStartModal from '../components/check/CheckPlanStartModal.vue'
import { useQcRealtimeReload } from '../composables/useQcRealtimeBridge'
import {
  PLAN_STATUS_OPTIONS,
  cancelCheckPlan,
  deleteChecklist,
  listCheckPlans,
  listChecklists,
  type QcCheckAssigneeTpl,
  type QcCheckPlan,
  type QcChecklist,
} from '../api/check'
import { ApiError } from '../api/http'
import { listCheckAssigneeRoles, listDeptLookups, type DeptLookup } from '../api/lookup'
import { checkPlanStatusType } from '../utils/checkStatusTag'
import { createTablePagination, resetTablePage } from '../utils/tablePagination'
import {
  buildChecklistColumns,
  buildPlanColumns,
  buildTplColumns,
} from './qc/checkListColumns'
import { buildPlanGroups, type PlanGroup } from './qc/planGroups'
import { useAssigneeTpl } from './qc/useAssigneeTpl'
import { useChecklistDrawer } from './qc/useChecklistDrawer'
import { usePlanForm } from './qc/usePlanForm'
import { usePlanPaging } from './qc/usePlanPaging'
import { usePlanStart } from './qc/usePlanStart'

const router = useRouter()
const message = useMessage()
const dialog = useDialog()

const tab = ref<'plans' | 'checklists'>('plans')
const loading = ref(false)
const plans = ref<QcCheckPlan[]>([])
const checklists = ref<QcChecklist[]>([])
const filterStatus = ref<string | null>(null)
const filterOverdueOnly = ref(false)
const wardOptions = ref<SelectOption[]>([])
const checkAssigneeRoles = ref<string[]>([])
const planTableMaxHeight = 280
const checklistPagination = createTablePagination(20)

const checklistOptions = computed<SelectOption[]>(() =>
  checklists.value
    .filter((c) => c.enabled)
    .map((c) => ({ label: `${c.name}（${c.code}）`, value: c.id })),
)

const {
  checklistDrawer,
  checklistDrawerTitle,
  checklistEditId,
  openChecklistCreate,
  openChecklistEdit,
  closeChecklistDrawer,
  onChecklistSaved,
} = useChecklistDrawer({ tab, loadChecklists })

const tpl = useAssigneeTpl()
const {
  tpls,
  applyTplId,
  saveTplModal,
  saveTplName,
  saveTplRemark,
  savingTpl,
  manageTplModal,
  tplOptions,
  loadTpls,
} = tpl

const {
  planModal,
  saving,
  planForm,
  openCreatePlan,
  addTargetRow,
  removeTargetRow,
  onTargetWardChange,
  wardOptionsForRow,
  submitPlan,
  onApplyTpl,
  openSaveTpl,
  submitSaveTpl,
  openManageTpl,
  onDeleteTpl,
} = usePlanForm({
  checklistOptions,
  wardOptions,
  checkAssigneeRoles,
  tpl,
  loadPlans,
})

const { startModal, starting, startTarget, openStartBatch, openStartSingle, confirmStart } =
  usePlanStart({ loadPlans })

async function loadDepts() {
  try {
    const depts = await listDeptLookups()
    wardOptions.value = depts
      .filter((d: DeptLookup) => d.type === 'WARD')
      .map((d) => ({ label: `${d.name}（${d.code}）`, value: d.code }))
  } catch {
    wardOptions.value = []
  }
}

async function loadCheckAssigneeRoles() {
  try {
    checkAssigneeRoles.value = await listCheckAssigneeRoles()
  } catch {
    checkAssigneeRoles.value = []
  }
}

async function loadPlans() {
  loading.value = true
  try {
    plans.value = await listCheckPlans(filterStatus.value)
    planGroupPage.value = 1
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载计划失败')
  } finally {
    loading.value = false
  }
}

async function loadChecklists() {
  loading.value = true
  try {
    checklists.value = await listChecklists()
    resetTablePage(checklistPagination)
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载检查表失败')
  } finally {
    loading.value = false
  }
}

async function onTabChange(name: string) {
  if (name === 'plans') await loadPlans()
  else await loadChecklists()
}

function onCancel(row: QcCheckPlan) {
  if (row.status !== 'PLANNED' && row.status !== 'IN_PROGRESS') {
    message.warning('当前状态不可取消')
    return
  }
  const inProgress = row.status === 'IN_PROGRESS'
  dialog.warning({
    title: '取消计划',
    content: inProgress
      ? `「${row.title}」已开始：取消后将丢弃草稿打分，并取消已下发的护理交证/整改任务。确认取消？`
      : `确认取消「${row.title}」？`,
    positiveText: '取消计划',
    negativeText: '返回',
    onPositiveClick: async () => {
      try {
        await cancelCheckPlan(row.id)
        message.success('已取消')
        await loadPlans()
      } catch (e) {
        message.error(e instanceof ApiError ? e.message : '操作失败')
      }
    },
  })
}

function onDeleteChecklist(row: QcChecklist) {
  dialog.warning({
    title: '删除检查表',
    content: `确认删除「${row.name}」？已被计划引用的不可删。`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        await deleteChecklist(row.id)
        message.success('已删除')
        await loadChecklists()
      } catch (e) {
        message.error(e instanceof ApiError ? e.message : '删除失败')
      }
    },
  })
}

onMounted(async () => {
  await Promise.all([loadDepts(), loadCheckAssigneeRoles(), loadTpls()])
  await loadChecklists()
  await loadPlans()
})

useQcRealtimeReload(['CHECK_CHANGED'], () => loadPlans())

const planGroups = computed<PlanGroup[]>(() =>
  buildPlanGroups(plans.value, filterOverdueOnly.value),
)
const { planGroupPage, planGroupPageSize, pagedPlanGroups } = usePlanPaging(planGroups)

const planColumns = computed<DataTableColumns<QcCheckPlan>>(() =>
  buildPlanColumns({
    statusType: checkPlanStatusType,
    openDetail: (id) => void router.push(`/check/plans/${id}`),
    openStartSingle,
    onCancel,
  }),
)

const checklistColumns = computed<DataTableColumns<QcChecklist>>(() =>
  buildChecklistColumns({
    openEdit: openChecklistEdit,
    onDelete: onDeleteChecklist,
  }),
)

const tplColumns = computed<DataTableColumns<QcCheckAssigneeTpl>>(() =>
  buildTplColumns({
    onApply: (id) => {
      manageTplModal.value = false
      void onApplyTpl(id)
    },
    onDelete: onDeleteTpl,
  }),
)
</script>

<template>
  <div class="check-page">
    <div class="check-toolbar">
      <div class="check-title">质控检查</div>
      <div class="check-toolbar-right">
        <template v-if="tab === 'plans'">
          <NSelect
            v-model:value="filterStatus"
            :options="PLAN_STATUS_OPTIONS"
            clearable
            placeholder="状态"
            style="width: 120px"
            size="small"
            @update:value="loadPlans"
          />
          <NButton
            size="small"
            :type="filterOverdueOnly ? 'error' : 'default'"
            :secondary="!filterOverdueOnly"
            @click="filterOverdueOnly = !filterOverdueOnly"
          >
            {{ filterOverdueOnly ? '仅逾期未开（已开）' : '仅逾期未开' }}
          </NButton>
          <NButton size="small" :loading="loading" @click="loadPlans">刷新</NButton>
          <NButton size="small" type="primary" @click="openCreatePlan">新建计划</NButton>
        </template>
        <template v-else>
          <NButton size="small" :loading="loading" @click="loadChecklists">刷新</NButton>
          <NButton size="small" type="primary" @click="openChecklistCreate">新建检查表</NButton>
        </template>
      </div>
    </div>

    <div class="check-body">
      <NTabs v-model:value="tab" type="line" @update:value="onTabChange">
        <NTabPane name="plans" tab="检查计划">
          <CheckPlanGroupsPane
            v-model:plan-group-page="planGroupPage"
            v-model:plan-group-page-size="planGroupPageSize"
            :loading="loading && tab === 'plans'"
            :plan-groups="planGroups"
            :paged-plan-groups="pagedPlanGroups"
            :plan-columns="planColumns"
            :plan-table-max-height="planTableMaxHeight"
            @start-batch="openStartBatch"
          />
        </NTabPane>
        <NTabPane name="checklists" tab="检查表">
          <div class="table-host">
            <NDataTable
              :loading="loading && tab === 'checklists'"
              :columns="checklistColumns"
              :data="checklists"
              :row-key="(r: QcChecklist) => r.id"
              :bordered="false"
              size="small"
              flex-height
              :pagination="checklistPagination"
            />
          </div>
        </NTabPane>
      </NTabs>
    </div>

    <CheckPlanCreateModal
      v-model:show="planModal"
      v-model:apply-tpl-id="applyTplId"
      :plan-form="planForm"
      :saving="saving"
      :checklist-options="checklistOptions"
      :tpl-options="tplOptions"
      :ward-options-for-row="wardOptionsForRow"
      @apply-tpl="onApplyTpl"
      @save-tpl="openSaveTpl"
      @manage-tpl="openManageTpl"
      @add-target="addTargetRow"
      @remove-target="removeTargetRow"
      @target-ward-change="onTargetWardChange"
      @submit="submitPlan"
    />

    <CheckAssigneeTplModals
      v-model:save-show="saveTplModal"
      v-model:manage-show="manageTplModal"
      v-model:save-tpl-name="saveTplName"
      v-model:save-tpl-remark="saveTplRemark"
      :saving-tpl="savingTpl"
      :tpls="tpls"
      :tpl-columns="tplColumns"
      @submit-save="submitSaveTpl"
    />

    <NDrawer
      :show="checklistDrawer != null"
      placement="right"
      :width="720"
      :mask-closable="false"
      @update:show="(v: boolean) => !v && closeChecklistDrawer()"
    >
      <NDrawerContent :title="checklistDrawerTitle" closable :native-scrollbar="false">
        <ChecklistEditView
          v-if="checklistDrawer != null"
          :key="checklistDrawer === 'new' ? 'new' : String(checklistDrawer)"
          :checklist-id="checklistEditId"
          @saved="onChecklistSaved"
          @cancel="closeChecklistDrawer"
        />
      </NDrawerContent>
    </NDrawer>

    <CheckPlanStartModal
      v-model:show="startModal"
      :starting="starting"
      :start-target="startTarget"
      @confirm="confirmStart"
    />
  </div>
</template>

<style scoped>
.check-page {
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

.check-toolbar {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 48px;
  border-bottom: 1px solid var(--color-border);
  padding: 0 16px;
}

.check-title {
  font-size: 14px;
  font-weight: 700;
}

.check-toolbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.check-body {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 0 16px 12px;
  overflow: hidden;
}

.check-body :deep(.n-tabs) {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.check-body :deep(.n-tabs-pane-wrapper),
.check-body :deep(.n-tab-pane) {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.table-host {
  flex: 1 1 auto;
  min-height: 0;
  height: 0;
  display: flex;
  flex-direction: column;
  padding-top: 8px;
}

.table-host > .n-data-table {
  flex: 1;
  height: 100%;
}
</style>
