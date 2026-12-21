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
  NText,
  useMessage,
} from 'naive-ui'
import type { FormInst, FormRules, SelectOption } from 'naive-ui'
import { ApiError } from '../../api/http'
import type { DeptLookup } from '../../api/lookup'
import {
  HAND_MATCH_SNIPPETS,
  createHandPatientModelRule,
  updateHandPatientModelRule,
  type HandPatientModel,
  type HandPatientModelRule,
} from '../../api/handPatientModels'
import JsonataContextHint from '../../components/JsonataContextHint.vue'

const handMatchContextSummary =
  '匹配时注入开班纳入的该病人就诊快照（lmn_visit + lmn_patient 联查字段）。'
const handMatchContextBullets = [
  'when 求值为 boolean；空或 true 为兜底。',
  '常用：nurseLevel、riskTags、diagnosis、bedNo、category。',
  '风险标 riskTags 是 tag_name 逗号拼接，用 $contains(riskTags, "跌倒")。',
  '病危/病重值域不统一，现阶段不作为匹配依据。',
]

const props = defineProps<{
  rule: HandPatientModelRule | null
  models: HandPatientModel[]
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
  modelCode: null as string | null,
  priority: 100,
  wardCode: '',
  enabled: true,
  matchJson: 'true',
})

const rules: FormRules = {
  modelCode: { required: true, message: '请选择模型', trigger: ['blur', 'change'] },
  matchJson: { required: true, message: '请填写匹配表达式', trigger: ['blur', 'input'] },
}

const modelOptions = computed<SelectOption[]>(() =>
  props.models.map((m) => ({
    label: `${m.name}（${m.code}）`,
    value: m.code,
  })),
)

const wardOptions = computed<SelectOption[]>(() => [
  { label: '全院', value: '' },
  ...props.wards.map((w) => ({ label: `${w.name}（${w.code}）`, value: w.code })),
])

const snippetOptions = HAND_MATCH_SNIPPETS.map((s) => ({ label: s.label, value: s.value }))

function resetForm() {
  form.modelCode = props.models[0]?.code ?? null
  form.priority = 100
  form.wardCode = ''
  form.enabled = true
  form.matchJson = 'true'
}

function fillForm(row: HandPatientModelRule) {
  form.modelCode = row.modelCode
  form.priority = row.priority
  form.wardCode = row.wardCode || ''
  form.enabled = row.enabled === 1
  form.matchJson = (row.matchJson || 'true').trim() || 'true'
}

watch(show, (open) => {
  if (!open) return
  if (props.rule) fillForm(props.rule)
  else resetForm()
})

function applySnippet(v: string | null) {
  if (!v) return
  form.matchJson = v
}

async function submit(): Promise<boolean> {
  try {
    await formRef.value?.validate()
  } catch {
    return false
  }
  const payload = {
    modelCode: String(form.modelCode),
    priority: form.priority,
    matchJson: form.matchJson.trim() || 'true',
    wardCode: form.wardCode || '',
    enabled: form.enabled ? 1 : 0,
  }
  saving.value = true
  try {
    if (props.rule == null) {
      await createHandPatientModelRule(payload)
      message.success('已创建规则')
    } else {
      await updateHandPatientModelRule(props.rule.id, payload)
      message.success('已保存规则')
    }
    show.value = false
    emit('saved')
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '保存失败')
    return false
  } finally {
    saving.value = false
  }
  return true
}
</script>

<template>
  <NModal
    v-model:show="show"
    preset="dialog"
    :title="props.rule == null ? '新增规则' : '编辑规则'"
    positive-text="保存"
    negative-text="取消"
    :loading="saving"
    style="width: 560px"
    @positive-click="submit"
  >
    <NScrollbar style="max-height: min(68vh, 640px)">
      <NForm
        ref="formRef"
        :model="form"
        :rules="rules"
        label-placement="left"
        label-width="88"
        class="edit-form"
      >
        <NFormItem label="模型" path="modelCode">
          <NSelect v-model:value="form.modelCode" :options="modelOptions" filterable />
        </NFormItem>
        <NFormItem label="优先级">
          <NInputNumber v-model:value="form.priority" style="width: 140px" />
          <NText depth="3" style="margin-left: 8px">越大越优先</NText>
        </NFormItem>
        <NFormItem label="病区">
          <NSelect
            v-model:value="form.wardCode"
            :options="wardOptions"
            filterable
            placeholder="全院"
          />
        </NFormItem>
        <NFormItem label="启用">
          <NSwitch v-model:value="form.enabled" />
        </NFormItem>
        <NFormItem label="快捷填入">
          <NSelect
            :value="null"
            :options="snippetOptions"
            placeholder="选一条示例写入下方"
            clearable
            @update:value="applySnippet"
          />
        </NFormItem>
        <NFormItem path="matchJson">
          <template #label>
            <span class="label-with-hint">
              匹配条件
              <JsonataContextHint
                title="匹配可用上下文"
                :summary="handMatchContextSummary"
                :bullets="handMatchContextBullets"
                doc-hint="docs/实施与AI/database（lmn_visit / lmn_patient / lmn_hand_patient_model_rule）"
              />
            </span>
          </template>
          <NInput
            v-model:value="form.matchJson"
            type="textarea"
            :autosize="{ minRows: 3, maxRows: 8 }"
            placeholder='JSONata，如 hasDanger = true or nurseLevel = "SPECIAL"'
            class="mono"
          />
        </NFormItem>
      </NForm>
    </NScrollbar>
  </NModal>
</template>

<style scoped>
.edit-form {
  padding-right: 8px;
}

.label-with-hint {
  display: inline-flex;
  align-items: center;
  gap: 2px;
}

.mono :deep(textarea) {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 13px;
}
</style>
