<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import {
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NModal,
  NScrollbar,
  NSelect,
  NSwitch,
  useMessage,
} from 'naive-ui'
import type { FormInst, FormRules, SelectOption } from 'naive-ui'
import {
  CARE_SOURCE_TYPES,
  DEFAULT_BRANCHES_JSON,
  DEFAULT_HIS_BRANCHES_JSON,
  DEFAULT_TASK_BRANCHES_JSON,
  HIS_OUT_SOURCE_CODES,
  HIS_SOURCE_CODES,
  TASK_SOURCE_CODES,
  createCareRule,
  formatWardScope,
  parseWardScope,
  updateCareRule,
  type CareRuleRow,
  type CareTplLookup,
} from '../../api/careRules'
import type { DeptLookup, SheetLookup } from '../../api/lookup'
import JsonataContextHint from '../../components/JsonataContextHint.vue'

const props = defineProps<{
  rule: CareRuleRow | null
  templates: CareTplLookup[]
  sheets: SheetLookup[]
  wards: DeptLookup[]
}>()

const show = defineModel<boolean>('show', { default: false })
const emit = defineEmits<{
  saved: []
}>()

const message = useMessage()
const saving = ref(false)
const formRef = ref<FormInst | null>(null)
const form = reactive({
  enabled: 1 as number,
  code: '',
  name: '',
  sourceType: 'SHEET',
  sourceCode: null as string | null,
  priority: 100,
  /** true = 全部病区（*）；false = 下方多选 */
  wardScopeAll: true,
  wardCodes: [] as string[],
  branchesJson: DEFAULT_BRANCHES_JSON,
})

const sourceTypeOptions: SelectOption[] = CARE_SOURCE_TYPES.map((o) => ({ ...o }))

const sheetOptions = computed<SelectOption[]>(() =>
  props.sheets.map((s) => ({ label: `${s.name}（${s.code}）`, value: s.code })),
)

const taskSourceCodeOptions: SelectOption[] = TASK_SOURCE_CODES.map((o) => ({ ...o }))
const hisSourceCodeOptions: SelectOption[] = HIS_SOURCE_CODES.map((o) => ({ ...o }))
const hisOutSourceCodeOptions: SelectOption[] = HIS_OUT_SOURCE_CODES.map((o) => ({ ...o }))

const sourceCodeOptions = computed<SelectOption[]>(() => {
  switch (form.sourceType) {
    case 'TASK':
      return taskSourceCodeOptions
    case 'HIS':
      return hisSourceCodeOptions
    case 'HIS_OUT':
      return hisOutSourceCodeOptions
    default:
      return sheetOptions.value
  }
})

const sourceCodeLabel = computed(() => {
  switch (form.sourceType) {
    case 'TASK':
      return '事件'
    case 'HIS':
      return '入站事件'
    case 'HIS_OUT':
      return '出站意图'
    default:
      return '文书'
  }
})

const branchesContextSummary = computed(() => {
  switch (form.sourceType) {
    case 'TASK':
      return 'TASK 完成：Data（任务全字段 + payload + complete 完成上下文）+ Patient / Visit 快照；when 为 boolean，then 为动作数组。'
    case 'HIS':
      return 'HIS 入站：Data（adapter 归一报文全量 + 落库派生字段）+ Patient / Visit 快照；when 为 boolean，then 为动作数组。'
    case 'HIS_OUT':
      return 'HIS 出站：Data（出站 body 全量 + response HIS 应答）+ Patient / Visit 快照；when 为 boolean，then 为动作数组。'
    default:
      return 'SHEET 归档：Data（记录头 + 全部项明细）+ Item.* 语法糖 + Patient / Visit 快照。'
  }
})

const branchesContextBullets = computed(() => {
  const common = [
    '共用环境键：Patient.* / Visit.*（事件处理后的病人就诊快照）、operatorEmpNo / operatorName、now（求值时刻）。',
    '路由键：eventType / category / action；when 求值为 boolean，then 为动作数组（applyTpl / stopTpl / riskTag…）。',
    '禁止 ItemMap（已废除）。',
  ]
  switch (form.sourceType) {
    case 'TASK':
      return [
        ...common,
        'Data.*：任务行全字段（id / taskType / title / status / sourceType / assigneeEmpNo / planTime / dueTime / wardCode / bedNo…）。',
        'Data.payload.*：任务 payload 解析后的对象（原 payload 列）。',
        'Data.complete.*：at（完成时刻）/ by / name / overdue（是否超时）/ proofs[]（扫码凭证 expect、value）/ evidence（证据内容）。',
        'status 是完成后的值：2=准时完成、7=超时完成；判断超时用 Data.complete.overdue，不要用 now。',
        '现行 taskType：his_task / patrol / sheet；危急值已迁独立表 lmn_critical_value，不再作为护理任务。',
      ]
    case 'HIS':
      return [
        ...common,
        'category：业务域（PATIENT / ORDER / TASK / DISPENSE / LAB / EXAM / CRITICAL / BLOOD / SURGERY / DICT）。',
        'action：本次事件码（如 PATIENT_ADMIT）。',
        'Data.*：adapter 归一报文全量 + 该就诊落库派生字段（同名字段以派生为准）。',
        '常用派生字段：hasOpenSurgery / dangerKind / isolationFlag / hasActiveAllergy / created / op / fromWard / toWard。',
        'Data.at：adapter 收到事件的时间。',
        '注意：Data 是事件当时的值，Patient.* / Visit.* 是落库后的当前快照，两者不要混用。',
        'eventType 是触发源（恒为 HIS_INBOUND），判断它没有意义，勿写进 when。',
      ]
    case 'HIS_OUT':
      return [
        ...common,
        'category：业务域（同入站）。',
        'action：本次出站 intent（如 ORDER_EXEC）。',
        'Data.*：出站 body 全量（如 Data.outcome.statusCode、Data.subject.cureNo）。',
        'Data.response.*：HIS 应答 —— status / httpStatus / body（能解析 JSON 即对象）/ raw（原文）/ vendorPath / errorMsg。',
        'Data.at：出站请求发起时刻。',
        'eventType 是触发源（恒为 HIS_OUTBOUND），勿写进 when。',
      ]
    default:
      return [
        ...common,
        'Data.*：sheetCode / sheetName / sheetCategory / recordId / score / at（归档时刻）。',
        'Data.record.*：recordTime（可回填）/ submitTime / signTime / status / signerId / signerName。',
        'Data.details.<项码>.value / text / additionalText / score / mappingCode：本次归档明细。',
        'Item.<项码>.Value / .Text / .Score：明细投影（LEVEL 自动归一 L/M/H、剔除空项），与 Data.details 同源但不等价；总分写 Data.score。',
        'Data.qc.*（仅质控类文书，如 QC_* / 含 ADVERSE|EVIDENCE）：kind / sheetCode / recordId。',
        '超时 / 跨天判断用 Data.at（归档时刻），不要用 now。',
      ]
  }
})

const tplOptions = computed<SelectOption[]>(() =>
  props.templates.map((t) => ({ label: `${t.name}（${t.code}）`, value: t.code })),
)

const wardOptions = computed<SelectOption[]>(() =>
  props.wards.map((w) => ({ label: `${w.name}（${w.code}）`, value: w.code })),
)

const editRules = computed<FormRules>(() => ({
  code: { required: true, message: '请填写规则编码', trigger: ['blur', 'input'] },
  name: { required: true, message: '请填写名称', trigger: ['blur', 'input'] },
  sourceType: { required: true, message: '请选择触发源', trigger: ['blur', 'change'] },
  sourceCode: {
    required: true,
    message: `请选择${sourceCodeLabel.value}`,
    trigger: ['blur', 'change'],
  },
  branchesJson: { required: true, message: '请填写规则分支', trigger: ['blur', 'input'] },
}))

function applyWardScopeToForm(raw: string | null | undefined) {
  const parsed = parseWardScope(raw)
  form.wardScopeAll = parsed.all
  form.wardCodes = parsed.codes
}

function onWardScopeAllChange(v: boolean) {
  form.wardScopeAll = v
  if (v) form.wardCodes = []
}

function onSourceTypeChange(v: string) {
  form.sourceType = v
  if (v === 'TASK') {
    form.sourceCode = 'TASK_COMPLETED'
    if (props.rule == null) {
      form.branchesJson = DEFAULT_TASK_BRANCHES_JSON
      if (!form.code) form.code = 'FLOW_SKIN_RESULT'
      if (!form.name) form.name = '皮试核对完成→皮试结果任务'
    }
  } else if (v === 'HIS') {
    form.sourceCode = HIS_SOURCE_CODES[0]?.value ?? null
    if (props.rule == null) {
      form.branchesJson = DEFAULT_HIS_BRANCHES_JSON
    }
  } else if (v === 'HIS_OUT') {
    form.sourceCode = HIS_OUT_SOURCE_CODES[0]?.value ?? null
    if (props.rule == null) {
      form.branchesJson = DEFAULT_HIS_BRANCHES_JSON
    }
  } else {
    form.sourceCode = props.sheets[0]?.code ?? null
    if (props.rule == null) {
      form.branchesJson = DEFAULT_BRANCHES_JSON
    }
  }
}

/** JSON 则格式化；JSONata 原文保留 */
function prettyConfig(raw: string): string {
  const t = raw.trim()
  if (!t.startsWith('{') && !t.startsWith('[')) return raw
  try {
    return JSON.stringify(JSON.parse(t), null, 2)
  } catch {
    return raw
  }
}

function assertBranches(raw: string) {
  const t = raw.trim()
  if (!t) throw new Error('branches 不能为空')
  let parsed: unknown
  try {
    parsed = JSON.parse(t)
  } catch {
    throw new Error('branches 不是合法 JSON')
  }
  if (!Array.isArray(parsed)) throw new Error('branches 须为数组 [{when, then}, …]')
  for (let i = 0; i < parsed.length; i++) {
    const b = parsed[i] as { when?: unknown; then?: unknown }
    if (!b || typeof b !== 'object') throw new Error(`branches[${i}] 须为对象`)
    if (typeof b.when !== 'string' || !b.when.trim()) throw new Error(`branches[${i}].when 不能为空`)
    if (b.then === undefined || b.then === null) throw new Error(`branches[${i}].then 不能为空`)
  }
}

function fillThenAddTpl(code: string | null) {
  if (!code) return
  try {
    const arr = JSON.parse((form.branchesJson || '').trim() || '[]') as Array<{
      when?: string
      then?: unknown
    }>
    if (!Array.isArray(arr) || arr.length === 0) {
      arr.length = 0
      arr.push({
        when: 'true',
        then: [{ type: 'applyTpl', tpl: code }],
      })
    } else {
      const first = arr[0]
      const then = first.then
      if (Array.isArray(then)) {
        then.push({ type: 'applyTpl', tpl: code })
      } else if (then && typeof then === 'object') {
        ;(then as Record<string, unknown>).addTpl = code
      } else {
        first.then = [{ type: 'applyTpl', tpl: code }]
      }
    }
    form.branchesJson = JSON.stringify(arr, null, 2)
  } catch {
    message.warning('branchesJson 不是合法 JSON，无法填入模板码')
  }
}

watch(show, (open) => {
  if (!open) return
  const row = props.rule
  if (row) {
    form.enabled = row.enabled
    form.code = row.code
    form.name = row.name
    form.sourceType = row.sourceType
    form.sourceCode = row.sourceCode
    form.priority = row.priority
    applyWardScopeToForm(row.wardScope)
    form.branchesJson = prettyConfig(row.branchesJson)
    return
  }
  form.enabled = 1
  form.code = ''
  form.name = ''
  form.sourceType = 'SHEET'
  form.sourceCode = props.sheets[0]?.code ?? null
  form.priority = 100
  applyWardScopeToForm('*')
  form.branchesJson = DEFAULT_BRANCHES_JSON
})

async function submit(): Promise<boolean> {
  try {
    await formRef.value?.validate()
  } catch {
    return false
  }
  try {
    assertBranches(form.branchesJson)
  } catch (error) {
    message.error(error instanceof Error ? error.message : '配置无效')
    return false
  }
  if (!form.wardScopeAll && form.wardCodes.length === 0) {
    message.error('请选择病区，或勾选全部病区')
    return false
  }
  saving.value = true
  try {
    const payload = {
      name: form.name.trim(),
      sourceType: form.sourceType,
      sourceCode: (form.sourceCode ?? '').trim(),
      enabled: form.enabled,
      priority: form.priority,
      wardScope: formatWardScope(form.wardScopeAll, form.wardCodes),
      branchesJson: form.branchesJson.trim(),
    }
    if (props.rule == null) {
      await createCareRule({ ...payload, code: form.code.trim() })
      message.success('已创建')
    } else {
      await updateCareRule(props.rule.code, payload)
      message.success('已更新')
    }
    show.value = false
    emit('saved')
    return true
  } catch (error) {
    message.error(error instanceof Error ? error.message : '保存失败')
    return false
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <NModal
    v-model:show="show"
    preset="dialog"
    :title="props.rule ? '编辑规则' : '新增规则'"
    positive-text="确认"
    negative-text="取消"
    :loading="saving"
    style="width: 720px"
    @positive-click="submit"
  >
    <NScrollbar style="max-height: min(68vh, 640px)">
      <NForm
        ref="formRef"
        :model="form"
        :rules="editRules"
        label-placement="left"
        label-width="100"
        label-align="right"
        class="edit-form"
      >
        <NFormItem label="启用">
          <NSwitch v-model:value="form.enabled" :checked-value="1" :unchecked-value="0" />
        </NFormItem>
        <NFormItem label="规则编码" path="code" required>
          <NInput v-model:value="form.code" :disabled="props.rule != null" placeholder="如 FALL / FLOW_SKIN_RESULT" />
        </NFormItem>
        <NFormItem label="名称" path="name" required>
          <NInput v-model:value="form.name" placeholder="显示名称" />
        </NFormItem>
        <NFormItem label="触发源" path="sourceType" required>
          <NSelect
            :value="form.sourceType"
            :options="sourceTypeOptions"
            @update:value="onSourceTypeChange"
          />
        </NFormItem>
        <NFormItem :label="sourceCodeLabel" path="sourceCode" required>
          <NSelect
            v-model:value="form.sourceCode"
            :options="sourceCodeOptions"
            filterable
            tag
            :placeholder="sourceCodeLabel"
          />
        </NFormItem>
        <NFormItem label="优先级">
          <NInputNumber v-model:value="form.priority" :step="10" class="sort-input" />
        </NFormItem>
        <NFormItem label="全部病区">
          <NSwitch :value="form.wardScopeAll" @update:value="onWardScopeAllChange" />
        </NFormItem>
        <NFormItem v-if="!form.wardScopeAll" label="适用病区" required>
          <NSelect
            v-model:value="form.wardCodes"
            :options="wardOptions"
            multiple
            filterable
            clearable
            placeholder="选择可触发本规则的病区"
          />
        </NFormItem>
        <NFormItem label="填入模板">
          <NSelect
            :options="tplOptions"
            clearable
            filterable
            placeholder="选择后写入首分支的开措施包动作"
            @update:value="fillThenAddTpl"
          />
        </NFormItem>
        <NFormItem path="branchesJson" required>
          <template #label>
            <span class="label-with-hint">
              规则分支
              <JsonataContextHint
                title="规则分支可用上下文"
                :summary="branchesContextSummary"
                :bullets="branchesContextBullets"
                doc-hint="docs/实施与AI/database（lmn_care_rule / lmn_visit / lmn_patient）"
              />
            </span>
          </template>
          <NInput v-model:value="form.branchesJson" type="textarea" :rows="16" class="binds-input" />
        </NFormItem>
        <p class="sp-hint">
          有序分支 [{when, then}, …]，先匹配的生效。常用 then：applyTpl / stopTpl / riskTag。
        </p>
      </NForm>
    </NScrollbar>
  </NModal>
</template>

<style scoped>
.edit-form {
  padding-right: 8px;
}
.binds-input :deep(textarea) {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}
.sort-input {
  width: 140px;
}
.sp-hint {
  margin: 0 0 8px 100px;
  color: var(--color-text-secondary);
  font-size: 12px;
  line-height: 1.5;
}
.label-with-hint {
  display: inline-flex;
  align-items: center;
  gap: 2px;
}
</style>
