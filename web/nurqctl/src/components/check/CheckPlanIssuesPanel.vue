<script setup lang="ts">
import {
  NButton,
  NCheckbox,
  NCheckboxGroup,
  NDatePicker,
  NInput,
  NSelect,
  NSpace,
  NTag,
  type SelectOption,
} from 'naive-ui'
import {
  ISSUE_FOLLOWUP_OPTIONS,
  ISSUE_SEVERITY_OPTIONS,
  type QcCheckEvidenceForm,
  type QcCheckIssue,
} from '../../api/check'
import {
  TEMP_PART_OPTIONS,
  type IssueDraft,
} from '../../composables/checkPlan/checkPlanDetailTypes'
import { QC_WORK_STATUS } from '../../utils/qcWorkStatus'

defineProps<{
  issues: IssueDraft[]
  editing: boolean
  improving: boolean
  saving: boolean
  defaultOwnerEmpNo: string | null
  assigneeName: string | null | undefined
  itemOptions: SelectOption[]
  userOptions: SelectOption[]
  issueDraftEditable: (issue: IssueDraft) => boolean
  issueAssignEditable: (issue: IssueDraft) => boolean
  issueServerRow: (id: number | null) => QcCheckIssue | undefined
  canFollowIssue: (id: number | null) => boolean
  followupType: (result: string | null | undefined) => 'success' | 'error' | 'default'
  issueEvidenceDisplayLines: (issue: IssueDraft) => Array<{
    key: string
    label: string
    form: QcCheckEvidenceForm | null
    viewable: boolean
  }>
}>()

const emit = defineEmits<{
  addIssue: []
  removeIssue: [idx: number]
  persistNewIssue: [issue: IssueDraft]
  assign: [issue: IssueDraft]
  followup: [issue: IssueDraft, result: string]
  pushSub: [issue: IssueDraft]
  removeSub: [issue: IssueDraft, key: string]
  openEvidenceForm: [form: QcCheckEvidenceForm]
}>()
</script>

<template>
  <div class="issue-head">
    <div class="issue-head-main">
      <h3>整改问题</h3>
      <span v-if="editing" class="issue-owner-hint">执行中只打分；提交后进入整改再添加问题</span>
      <span v-else-if="defaultOwnerEmpNo && improving" class="issue-owner-hint">
        默认责任人：{{ assigneeName || defaultOwnerEmpNo }}（可改）
      </span>
    </div>
    <NButton v-if="improving" size="small" @click="emit('addIssue')">添加问题</NButton>
  </div>
  <div v-if="editing" class="empty">提交打分后进入整改，再在本区添加问题</div>
  <div v-else-if="!issues.length" class="empty">暂无问题（可不添加，直接完成检查）</div>

  <div
    v-for="(issue, idx) in issues"
    v-show="!editing"
    :key="issue.id ?? `new-${idx}`"
    class="issue-block"
  >
    <div class="issue-row">
      <div class="issue-field" style="width: 180px">
        <div class="issue-field-label"><span class="req">*</span>关联条目</div>
        <NSelect
          v-model:value="issue.itemId"
          :options="itemOptions"
          :disabled="!issueDraftEditable(issue)"
          placeholder="选择条目"
        />
      </div>
      <div class="issue-field" style="width: 100px">
        <div class="issue-field-label"><span class="req">*</span>严重程度</div>
        <NSelect
          v-model:value="issue.severity"
          :options="ISSUE_SEVERITY_OPTIONS"
          :disabled="!issueDraftEditable(issue)"
        />
      </div>
      <div class="issue-field issue-field-grow">
        <div class="issue-field-label"><span class="req">*</span>问题描述</div>
        <NInput
          v-model:value="issue.description"
          :disabled="!issueDraftEditable(issue)"
          placeholder="填写问题描述"
        />
      </div>
      <NButton
        v-if="
          issueDraftEditable(issue) ||
          (improving && issue.id && issueServerRow(issue.id)?.status === QC_WORK_STATUS.PENDING)
        "
        size="tiny"
        tertiary
        type="error"
        style="align-self: center"
        @click="emit('removeIssue', idx)"
      >
        删
      </NButton>
      <NButton
        v-if="issueDraftEditable(issue)"
        size="tiny"
        type="primary"
        style="align-self: center"
        :loading="saving"
        @click="emit('persistNewIssue', issue)"
      >
        保存问题
      </NButton>
    </div>
    <div class="issue-row">
      <div class="issue-field" style="width: 200px">
        <div class="issue-field-label"><span class="req">*</span>整改责任人</div>
        <NSelect
          v-model:value="issue.ownerEmpNo"
          :options="userOptions"
          :disabled="!issueAssignEditable(issue)"
          filterable
          :clearable="issueAssignEditable(issue)"
          placeholder="选择责任人"
        />
      </div>
      <div class="issue-field" style="width: 150px">
        <div class="issue-field-label">完成日</div>
        <NDatePicker
          v-model:formatted-value="issue.dueDate"
          value-format="yyyy-MM-dd"
          type="date"
          :clearable="issueAssignEditable(issue)"
          :disabled="!issueAssignEditable(issue)"
          placeholder="可选"
        />
      </div>
      <template v-if="improving && issue.id">
        <NTag
          size="small"
          :type="issueServerRow(issue.id)?.status === QC_WORK_STATUS.DONE ? 'success' : 'warning'"
          :bordered="false"
        >
          {{ issueServerRow(issue.id)?.statusLabel || '待整改' }}
        </NTag>
        <NButton
          v-if="issueServerRow(issue.id)?.status === QC_WORK_STATUS.PENDING"
          size="tiny"
          :loading="saving"
          @click="emit('assign', issue)"
        >
          指派
        </NButton>
        <NButton
          v-if="issueServerRow(issue.id)?.followupResult"
          size="tiny"
          secondary
          :type="followupType(issueServerRow(issue.id)?.followupResult)"
          disabled
        >
          {{
            issueServerRow(issue.id)?.status === QC_WORK_STATUS.PENDING &&
            issueServerRow(issue.id)?.followupResult === 'INEFFECTIVE'
              ? '打回'
              : '追踪'
          }}
          ·
          {{
            issueServerRow(issue.id)?.followupResultLabel ||
            issueServerRow(issue.id)?.followupResult
          }}
        </NButton>
        <template v-if="canFollowIssue(issue.id)">
          <NButton
            v-for="opt in ISSUE_FOLLOWUP_OPTIONS"
            :key="opt.value"
            size="tiny"
            :secondary="issueServerRow(issue.id)?.followupResult !== opt.value"
            :type="opt.type"
            :loading="saving"
            @click="emit('followup', issue, opt.value)"
          >
            {{ opt.label }}
          </NButton>
        </template>
      </template>
    </div>
    <div class="sub-block">
      <div class="sub-head">
        {{
          editing
            ? '整改证据（可选；不填则责任人确认完成）'
            : improving
              ? '整改证据（可逐条查看；整题评有效/无效，全部有效方可完成检查）'
              : issueEvidenceDisplayLines(issue).length
                ? '整改证据'
                : '整改证据（无）'
        }}
      </div>
      <div
        v-if="
          improving &&
          issueServerRow(issue.id)?.status === QC_WORK_STATUS.PENDING &&
          issueServerRow(issue.id)?.followupNote
        "
        class="return-reason"
      >
        打回：{{ issueServerRow(issue.id)?.followupNote }}
      </div>
      <div v-if="issueDraftEditable(issue)" class="sub-list">
        <NTag
          v-for="sub in issue.subs"
          :key="sub.key"
          size="small"
          closable
          :bordered="false"
          style="margin: 0 6px 6px 0"
          @close="emit('removeSub', issue, sub.key)"
        >
          {{ sub.label }}
        </NTag>
      </div>
      <div v-if="issueDraftEditable(issue)" class="sub-add">
        <NInput
          v-model:value="issue.pendingName"
          placeholder="名称（可选）"
          style="width: 120px"
          size="small"
        />
        <NCheckboxGroup v-model:value="issue.pendingParts">
          <NSpace>
            <NCheckbox
              v-for="p in TEMP_PART_OPTIONS"
              :key="p.value"
              :value="p.value"
              :label="p.label"
            />
          </NSpace>
        </NCheckboxGroup>
        <NButton size="tiny" :disabled="!issue.pendingParts.length" @click="emit('pushSub', issue)">
          添加证据
        </NButton>
      </div>
      <ul
        v-else-if="issueEvidenceDisplayLines(issue).length"
        class="sub-lines"
        :class="{ 'is-combo': issueEvidenceDisplayLines(issue).length > 1 }"
      >
        <li
          v-for="(line, lineIdx) in issueEvidenceDisplayLines(issue)"
          :key="line.key"
          class="sub-line"
        >
          <i
            v-if="issueEvidenceDisplayLines(issue).length > 1"
            class="brace"
            :class="{
              first: lineIdx === 0,
              last: lineIdx === issueEvidenceDisplayLines(issue).length - 1,
            }"
          />
          <div class="sub-label">
            {{ line.label }}
            <NTag
              v-if="line.form?.status === 1"
              size="tiny"
              type="warning"
              :bordered="false"
              class="sub-status"
            >
              草稿
            </NTag>
            <NTag
              v-else-if="line.form?.status === 2 || line.viewable"
              size="tiny"
              type="success"
              :bordered="false"
              class="sub-status"
            >
              已交
            </NTag>
            <NTag
              v-else-if="improving && issueServerRow(issue.id)?.status === QC_WORK_STATUS.PENDING"
              size="tiny"
              type="warning"
              :bordered="false"
              class="sub-status"
            >
              待交
            </NTag>
          </div>
          <div class="sub-ops">
            <NButton
              v-if="line.viewable && line.form"
              size="tiny"
              type="success"
              secondary
              @click="emit('openEvidenceForm', line.form)"
            >
              查看证据
            </NButton>
          </div>
        </li>
      </ul>
      <div
        v-else-if="improving && issueServerRow(issue.id)?.status === QC_WORK_STATUS.DONE"
        class="sub-pending"
      >
        无证据要求，责任人已确认完成
      </div>
      <div
        v-else-if="
          improving &&
          issueServerRow(issue.id)?.status === QC_WORK_STATUS.PENDING &&
          issue.subs.length
        "
        class="sub-pending"
      >
        待责任人交证
      </div>
    </div>
    <div v-if="issueServerRow(issue.id)?.doneNote" class="done-note">
      完成说明：{{ issueServerRow(issue.id)?.doneNote }}
    </div>
  </div>
</template>

<style scoped src="./CheckPlanIssuesPanel.css"></style>
