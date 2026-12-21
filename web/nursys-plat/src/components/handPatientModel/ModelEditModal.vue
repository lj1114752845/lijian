<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import {
  NCheckbox,
  NCheckboxGroup,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NModal,
  NScrollbar,
  NSpace,
  NSwitch,
  NText,
  useMessage,
} from 'naive-ui'
import type { FormInst, FormRules } from 'naive-ui'
import { ApiError } from '../../api/http'
import {
  HAND_FIELD_OPTIONS,
  buildDefaultJson,
  buildFieldsJson,
  createHandPatientModel,
  parseDefaultJson,
  parseFieldsJson,
  updateHandPatientModel,
  type HandFieldDef,
  type HandPatientModel,
} from '../../api/handPatientModels'
import JsonataContextHint from '../../components/JsonataContextHint.vue'

const handDefaultContextSummary =
  '每个字段可单独填写固定文字，也可以写 JSONata 表达式；开班时按当前病人求值一次。'
const handDefaultContextBullets = [
  '求值结果为字符串时采用结果，否则按填写的文字原样显示。',
  '可用病人字段：bedNo、name、sex、ageText、diagnosis、nurseLevel、dangerLevel、hasDanger、riskTags。',
  '字符串拼接用 &，条件用 cond ? a : b；固定文案直接输入即可。',
  '保存时校验 JSON 结构，字段只能是当前勾选的填写字段。',
]

const props = defineProps<{
  model: HandPatientModel | null
}>()

const show = defineModel<boolean>('show', { default: false })
const emit = defineEmits<{
  saved: []
}>()

const message = useMessage()
const saving = ref(false)
const formRef = ref<FormInst | null>(null)
const form = reactive({
  code: '',
  name: '',
  sortOrder: 10,
  enabled: true,
  fieldCodes: [] as string[],
  requiredCodes: [] as string[],
  defaults: {} as Record<string, string>,
})

const rules: FormRules = {
  code: { required: true, message: '请填写模型编码', trigger: ['blur', 'input'] },
  name: { required: true, message: '请填写名称', trigger: ['blur', 'input'] },
}

const fieldLabel = (code: string) =>
  HAND_FIELD_OPTIONS.find((f) => f.value === code)?.label ?? code

function ensureDefaultKeys() {
  for (const code of form.fieldCodes) {
    if (form.defaults[code] == null) form.defaults[code] = ''
  }
}

function resetForm() {
  form.code = ''
  form.name = ''
  form.sortOrder = 10
  form.enabled = true
  form.fieldCodes = ['focus_note']
  form.requiredCodes = ['focus_note']
  form.defaults = {}
  ensureDefaultKeys()
}

function fillForm(row: HandPatientModel) {
  const known = new Set<string>(HAND_FIELD_OPTIONS.map((opt) => opt.value))
  const fields = parseFieldsJson(row.fieldsJson).filter((f) => known.has(f.code))
  form.code = row.code
  form.name = row.name
  form.sortOrder = row.sortOrder
  form.enabled = row.enabled === 1
  form.fieldCodes = fields.map((f) => f.code)
  form.requiredCodes = fields.filter((f) => f.required).map((f) => f.code)
  form.defaults = parseDefaultJson(row.defaultJson)
  ensureDefaultKeys()
}

watch(show, (open) => {
  if (!open) return
  if (props.model) fillForm(props.model)
  else resetForm()
})

function onFieldCodesChange(codes: (string | number)[]) {
  const next = codes.map(String)
  form.fieldCodes = next
  form.requiredCodes = form.requiredCodes.filter((c) => next.includes(c))
  ensureDefaultKeys()
}

async function submit(): Promise<boolean> {
  try {
    await formRef.value?.validate()
  } catch {
    return false
  }
  if (!form.fieldCodes.length) {
    message.warning('至少勾选一个填写字段')
    return false
  }
  const fields: HandFieldDef[] = form.fieldCodes.map((code) => ({
    code,
    required: form.requiredCodes.includes(code),
  }))
  const payload = {
    code: form.code.trim().toUpperCase(),
    name: form.name.trim(),
    fieldsJson: buildFieldsJson(fields),
    defaultJson: buildDefaultJson(form.defaults, form.fieldCodes),
    sortOrder: form.sortOrder,
    enabled: form.enabled ? 1 : 0,
  }
  saving.value = true
  try {
    if (props.model == null) {
      await createHandPatientModel(payload)
      message.success('已创建模型')
    } else {
      await updateHandPatientModel(props.model.id, payload)
      message.success('已保存模型')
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
    :title="props.model == null ? '新增模型' : '编辑模型'"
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
        <NFormItem label="编码" path="code">
          <NInput
            v-model:value="form.code"
            :disabled="props.model != null"
            placeholder="如 NORMAL / SBAR"
            style="text-transform: uppercase"
          />
        </NFormItem>
        <NFormItem label="名称" path="name">
          <NInput v-model:value="form.name" placeholder="显示名" />
        </NFormItem>
        <NFormItem label="排序">
          <NInputNumber v-model:value="form.sortOrder" :min="0" style="width: 140px" />
        </NFormItem>
        <NFormItem label="启用">
          <NSwitch v-model:value="form.enabled" />
        </NFormItem>
        <NFormItem label="填写字段">
          <NCheckboxGroup :value="form.fieldCodes" @update:value="onFieldCodesChange">
            <NSpace vertical :size="6">
              <NCheckbox
                v-for="opt in HAND_FIELD_OPTIONS"
                :key="opt.value"
                :value="opt.value"
                :label="opt.label"
              />
            </NSpace>
          </NCheckboxGroup>
        </NFormItem>
        <NFormItem v-if="form.fieldCodes.length" label="必填">
          <NCheckboxGroup v-model:value="form.requiredCodes">
            <NSpace vertical :size="6">
              <NCheckbox
                v-for="code in form.fieldCodes"
                :key="code"
                :value="code"
                :label="fieldLabel(code)"
              />
            </NSpace>
          </NCheckboxGroup>
        </NFormItem>
        <NFormItem v-if="form.fieldCodes.length">
          <template #label>
            <span class="label-with-hint">
              默认文案
              <JsonataContextHint
                title="默认文案可用上下文"
                :summary="handDefaultContextSummary"
                :bullets="handDefaultContextBullets"
                doc-hint="docs/实施与AI/database（lmn_visit / lmn_patient）"
              />
            </span>
          </template>
          <NSpace vertical style="width: 100%">
            <NText depth="3" style="font-size: 12px">
              {{ handDefaultContextSummary }}
            </NText>
            <div v-for="code in form.fieldCodes" :key="code" class="default-field">
              <div class="default-field__label">{{ fieldLabel(code) }}</div>
              <NInput
                v-model:value="form.defaults[code]"
                type="textarea"
                :rows="2"
                :resizable="true"
                placeholder='固定文案，或 JSONata，如 bedNo & "床 " & name'
                class="mono"
              />
            </div>
          </NSpace>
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

.default-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  width: 100%;
}

.default-field__label {
  font-size: 12px;
  color: var(--n-text-color-2);
}
</style>
