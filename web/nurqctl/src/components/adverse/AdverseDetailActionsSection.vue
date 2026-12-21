<script setup lang="ts">
import {
  NAutoComplete,
  NButton,
  NCheckbox,
  NCheckboxGroup,
  NDatePicker,
  NForm,
  NFormItem,
  NInput,
  NSelect,
  NSpace,
  NTag,
} from 'naive-ui'
import type { SelectOption } from 'naive-ui'
import { FOLLOWUP_OPTIONS, type AdverseAction, type AdverseEvent } from '../../api/adverse'
import type { ActionSubLine } from '../../composables/useAdverseDetail'
import { QC_WORK_STATUS } from '../../utils/qcWorkStatus'

const pendingName = defineModel<string>('pendingName', { required: true })
const pendingParts = defineModel<string[]>('pendingParts', { required: true })
const pendingSubs = defineModel<
  Array<{
    key: string
    kind: 'evidence'
    name: string
    label: string
    parts?: string[]
  }>
>('pendingSubs', { required: true })

defineProps<{
  row: AdverseEvent
  canHandle: boolean
  saving: boolean
  canCloseAdverse: boolean
  actionForm: {
    content: string
    ownerEmpNo: string | null
    dueDate: string | null
  }
  actionPresetOptions: Array<{ label: string; value: string }>
  userOptions: SelectOption[]
  tempPartOptions: Array<{ label: string; value: string }>
  showActionMenu: () => boolean
  actionSubLines: (action: AdverseAction) => ActionSubLine[]
  hasOpenAction: (actions: AdverseAction[] | null | undefined) => boolean
  followupType: (result: string | null | undefined) => 'success' | 'warning' | 'error' | 'default'
  isWeakResult: (result: string | null | undefined) => boolean
  canEditSubs: (action: AdverseAction) => boolean
  canFollow: (action: AdverseAction) => boolean
}>()

const emit = defineEmits<{
  pushPendingSub: []
  removePendingSub: [key: string]
  addAction: []
  openSubLine: [action: AdverseAction, line: ActionSubLine]
  followup: [action: AdverseAction, result: string]
  deleteAction: [action: AdverseAction]
  startAnalysis: []
  return: []
  close: []
}>()
</script>

<template>
  <!-- 整改措施 -->
  <div
    v-if="
      row.status === 'IMPROVING' ||
      row.status === 'CLOSED' ||
      (row.actions && row.actions.length)
    "
    class="section"
  >
    <h2>整改与追踪</h2>
    <p class="section-hint">
      措施完成后点「有效 / 部分有效 / 无效」。无效或部分有效必须填写打回原因，措施退回责任人修改；全部完成并评为有效后才能结案。子措施行可单独查看已填证据或文书。
    </p>
    <p v-if="hasOpenAction(row.actions)" class="section-hint warn">
      还有未完成或已打回的措施。责任人改完并评为有效之前不能结案。
    </p>
    <NForm
      v-if="canHandle && row.status === 'IMPROVING'"
      class="action-add"
      label-placement="top"
      require-mark-placement="right"
      :show-feedback="false"
    >
      <div class="action-row action-row-head">
        <NFormItem label="措施内容" required class="action-field action-field-content">
          <NAutoComplete
            v-model:value="actionForm.content"
            :options="actionPresetOptions"
            :get-show="showActionMenu"
            clearable
            placeholder="措施组主题，可点快捷项"
          />
        </NFormItem>
        <NFormItem label="责任人" required class="action-field action-field-owner">
          <NSelect
            v-model:value="actionForm.ownerEmpNo"
            :options="userOptions"
            filterable
            clearable
            :consistent-menu-width="false"
            :placeholder="row.wardCode ? '本病区职工' : '事件无病区，无法指派'"
            :disabled="!row.wardCode"
          />
        </NFormItem>
        <NFormItem label="计划日" class="action-field action-field-due">
          <NDatePicker
            v-model:formatted-value="actionForm.dueDate"
            value-format="yyyy-MM-dd"
            type="date"
            clearable
            placeholder="选填"
            style="width: 100%"
          />
        </NFormItem>
        <div class="action-submit">
          <NButton type="primary" :loading="saving" @click="emit('addAction')">添加措施</NButton>
        </div>
      </div>
      <div class="action-row">
        <NFormItem label="证据子措施" class="action-field action-field-full">
          <div class="sub-add">
            <NInput
              v-model:value="pendingName"
              maxlength="100"
              placeholder="名称（选填）"
              style="width: 180px"
            />
            <NCheckboxGroup v-model:value="pendingParts" class="temp-parts">
              <NCheckbox
                v-for="part in tempPartOptions"
                :key="part.value"
                :value="part.value"
                :label="part.label"
              />
            </NCheckboxGroup>
            <NButton @click="emit('pushPendingSub')">加入</NButton>
          </div>
        </NFormItem>
        <ul v-if="pendingSubs.length" class="sub-lines" :class="{ 'is-combo': pendingSubs.length > 1 }">
          <li v-for="(line, i) in pendingSubs" :key="line.key" class="sub-line">
            <i
              v-if="pendingSubs.length > 1"
              class="brace"
              :class="{ first: i === 0, last: i === pendingSubs.length - 1 }"
            />
            <div class="sub-label">{{ line.label }}</div>
            <NButton size="tiny" quaternary type="error" @click="emit('removePendingSub', line.key)">
              移除
            </NButton>
          </li>
        </ul>
      </div>
    </NForm>
    <div v-if="!(row.actions || []).length" class="action-empty">尚未添加措施</div>
    <article v-for="action in row.actions || []" :key="action.id" class="measure">
      <header class="measure-head">
        <div class="measure-title">
          <div
            v-if="action.status === QC_WORK_STATUS.PENDING && action.followupNote"
            class="return-reason"
          >
            打回：{{ action.followupNote }}
          </div>
          <div class="measure-content">{{ action.content }}</div>
          <div class="measure-meta">
            {{ action.ownerName || action.ownerEmpNo || '—' }}
            · 计划 {{ action.dueDate || '—' }}
          </div>
        </div>
        <div class="measure-ops">
          <NButton size="tiny" secondary disabled>{{ action.statusLabel }}</NButton>
          <NButton
            v-if="action.followupResult"
            size="tiny"
            secondary
            :type="followupType(action.followupResult)"
            disabled
          >
            {{
              action.status === QC_WORK_STATUS.PENDING && isWeakResult(action.followupResult)
                ? '打回'
                : '追踪'
            }}
            · {{ action.followupResultLabel || action.followupResult }}
          </NButton>
          <NButton
            v-if="canEditSubs(action)"
            size="tiny"
            secondary
            type="error"
            @click="emit('deleteAction', action)"
          >
            删除
          </NButton>
          <NButton
            v-for="opt in canFollow(action) ? FOLLOWUP_OPTIONS : []"
            :key="opt.value"
            size="tiny"
            :secondary="action.followupResult !== opt.value"
            :type="opt.type"
            @click="emit('followup', action, opt.value)"
          >
            {{ opt.label }}
          </NButton>
        </div>
      </header>
      <ul class="sub-lines" :class="{ 'is-combo': actionSubLines(action).length > 1 }">
        <li v-if="!actionSubLines(action).length" class="sub-line">
          <div class="sub-label">确认完成</div>
        </li>
        <li v-for="(line, i) in actionSubLines(action)" :key="line.key" class="sub-line">
          <i
            v-if="actionSubLines(action).length > 1"
            class="brace"
            :class="{ first: i === 0, last: i === actionSubLines(action).length - 1 }"
          />
          <div class="sub-label">
            {{ line.label }}
            <NTag
              v-if="line.kind === 'evidence' && line.status === 1"
              size="tiny"
              type="warning"
              :bordered="false"
              class="sub-status"
            >
              草稿
            </NTag>
            <NTag
              v-else-if="line.status === 2"
              size="tiny"
              type="success"
              :bordered="false"
              class="sub-status"
            >
              已完成
            </NTag>
          </div>
          <NButton
            v-if="line.canView"
            size="tiny"
            quaternary
            type="primary"
            @click="emit('openSubLine', action, line)"
          >
            查看
          </NButton>
        </li>
      </ul>
    </article>
  </div>

  <div v-if="canHandle" class="actions">
    <NSpace justify="end">
      <NButton
        v-if="row.status === 'SUBMITTED'"
        type="primary"
        :loading="saving"
        @click="emit('startAnalysis')"
      >
        进入分析
      </NButton>
      <NButton
        v-if="row.status === 'SUBMITTED'"
        type="warning"
        :loading="saving"
        @click="emit('return')"
      >
        退回
      </NButton>
      <NButton
        v-if="row.status === 'IMPROVING'"
        type="success"
        :loading="saving"
        :disabled="!canCloseAdverse"
        @click="emit('close')"
      >
        结案
      </NButton>
    </NSpace>
  </div>
</template>

<style scoped>
.section {
  margin-top: 20px;
}

.section h2 {
  margin: 0 0 12px;
  font-size: 16px;
}

.action-add {
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin-bottom: 12px;
}

.action-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 12px;
  width: 100%;
}

.action-row-head {
  align-items: flex-end;
  flex-wrap: nowrap;
}

.action-field-content {
  flex: 1 1 auto;
  min-width: 160px;
}

.action-field {
  margin-bottom: 0;
}

.action-field-full {
  flex: 1 1 100%;
  min-width: 0;
}

.action-field-owner {
  flex: 0 0 200px;
  width: 200px;
}

.action-field-due {
  width: 160px;
  flex: 0 0 160px;
}

.action-submit {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  align-self: flex-end;
  gap: 8px;
  padding-bottom: 1px;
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
  align-items: center;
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

.measure-ops {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.section-hint {
  margin: -4px 0 12px;
  color: var(--color-text-secondary);
  font-size: 13px;
  line-height: 1.5;
}

.section-hint.warn {
  color: var(--color-error);
}

.return-reason {
  margin-top: 4px;
  color: var(--color-error);
  font-size: 13px;
  line-height: 1.45;
}

.sub-lines {
  list-style: none;
  margin: 4px 0 0;
  padding: 0;
}

.sub-line {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 8px;
  align-items: center;
  padding: 4px 0;
}

.is-combo .sub-line {
  grid-template-columns: 12px minmax(0, 1fr) auto;
}

.sub-status {
  margin-left: 6px;
  vertical-align: middle;
}

.sub-label {
  font-size: 13px;
  overflow-wrap: anywhere;
}

.brace {
  display: block;
  width: 10px;
  height: 100%;
  min-height: 22px;
  border-left: 2px solid var(--color-border);
  margin-left: 4px;
  box-sizing: border-box;
}

.brace.first {
  border-top: 2px solid var(--color-border);
  border-top-left-radius: 4px;
}

.brace.last {
  border-bottom: 2px solid var(--color-border);
  border-bottom-left-radius: 4px;
}

.sub-add {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  width: 100%;
}

.temp-parts {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 4px 12px;
}

.actions {
  margin-top: 18px;
  display: flex;
  justify-content: flex-end;
}
</style>
