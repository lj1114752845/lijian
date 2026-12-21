<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import {
  NCheckbox,
  NDivider,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NModal,
  NScrollbar,
  NSelect,
  useMessage,
} from 'naive-ui'
import type { FormInst, FormRules, SelectOption } from 'naive-ui'
import {
  CONTROL_TYPES,
  createSheetItem,
  updateSheetItem,
  type SheetItem,
  type UpsertItemPayload,
} from '../../api/sheet'
import type { SheetLookup } from '../../api/lookup'
import { flagOn, parseExtJson } from './sheetExt'

const props = defineProps<{
  sheetCode: string
  sheetLookups: SheetLookup[]
  item: SheetItem | null
  nextSortOrder: number
}>()

const show = defineModel<boolean>('show', { default: false })
const emit = defineEmits<{
  saved: []
}>()

const message = useMessage()
const formRef = ref<FormInst | null>(null)
const saving = ref(false)
const form = reactive({
  code: '',
  caption: '',
  controlType: 'Text',
  sortOrder: 0,
  groupName: '',
  mappingCode: null as string | null,
  readOnly: false,
  hide: false,
  required: false,
  placeholder: '',
  unit: '',
  /** 语音提取关键词 → ext.AsrKey；为空则回退标题 */
  asrKey: '',
  /** TableSheet：子文书模板编码 → ext.childSheetCode */
  childSheetCode: null as string | null,
  /** Combobox：选择快捷填 replace | append → ext.ComboboxPickMode */
  comboboxPickMode: 'replace' as 'replace' | 'append',
  optionSourceScript: '',
  preloadScript: '',
  triggerFields: '',
  uiExpr: '',
  dataExpr: '',
})

const controlTypeOptions = CONTROL_TYPES.map((t) => ({ label: t, value: t }))
const isTableSheetItem = computed(() => form.controlType === 'TableSheet')
const isComboboxItem = computed(() => form.controlType === 'Combobox')
const supportsAsr = computed(() => ['Number', 'Text', 'Memo'].includes(form.controlType))
const comboboxPickModeOptions = [
  { label: '替换内容', value: 'replace' },
  { label: '追加到末尾', value: 'append' },
]

/** 子文书下拉：启用文书列表，排除当前父文书；已配但不在列表中的码仍展示 */
const childSheetOptions = computed<SelectOption[]>(() => {
  const opts = props.sheetLookups
    .filter((s) => s.code !== props.sheetCode)
    .map((s) => ({ label: `${s.name}（${s.code}）`, value: s.code }))
  const cur = form.childSheetCode?.trim()
  if (cur && !opts.some((o) => o.value === cur)) {
    opts.unshift({ label: cur, value: cur })
  }
  return opts
})

const rules: FormRules = {
  code: { required: true, message: '请输入编码', trigger: ['blur', 'input'] },
  caption: { required: true, message: '请输入标题', trigger: ['blur', 'input'] },
  controlType: { required: true, message: '请选择控件类型', trigger: ['change'] },
  childSheetCode: {
    trigger: ['change', 'blur'],
    validator: (_rule, value: string | null) => {
      if (form.controlType !== 'TableSheet') return true
      if (value?.trim()) return true
      return new Error('TableSheet 须选择子文书')
    },
  },
}

function readItemExt(raw: string): void {
  const ext = parseExtJson(raw)
  form.readOnly = flagOn(ext.ReadOnly)
  form.hide = flagOn(ext.Hide)
  form.required = flagOn(ext.Required)
  form.placeholder = typeof ext.Placeholder === 'string' ? ext.Placeholder : ''
  form.unit = typeof ext.Unit === 'string' ? ext.Unit : ''
  form.asrKey = typeof ext.AsrKey === 'string' ? ext.AsrKey : ''
  const child = typeof ext.childSheetCode === 'string' ? ext.childSheetCode.trim() : ''
  form.childSheetCode = child || null
  form.comboboxPickMode = ext.ComboboxPickMode === 'append' ? 'append' : 'replace'
}

function resetForm() {
  form.code = ''
  form.caption = ''
  form.controlType = 'Text'
  form.sortOrder = props.nextSortOrder
  form.groupName = ''
  form.mappingCode = null
  form.readOnly = false
  form.hide = false
  form.required = false
  form.placeholder = ''
  form.unit = ''
  form.asrKey = ''
  form.childSheetCode = null
  form.comboboxPickMode = 'replace'
  form.optionSourceScript = ''
  form.preloadScript = ''
  form.triggerFields = ''
  form.uiExpr = ''
  form.dataExpr = ''
}

function fillForm(row: SheetItem) {
  form.code = row.code
  form.caption = row.caption
  form.controlType = row.controlType
  form.sortOrder = row.sortOrder
  form.groupName = row.groupName || ''
  form.mappingCode = row.mappingCode || null
  form.optionSourceScript = row.optionSourceScript || ''
  form.preloadScript = row.preloadScript || ''
  form.triggerFields = row.triggerFields || ''
  form.uiExpr = row.uiExpr || ''
  form.dataExpr = row.dataExpr || ''
  readItemExt(row.extProperties || '')
}

watch(show, (open) => {
  if (!open) return
  if (props.item) fillForm(props.item)
  else resetForm()
})

function buildPayload(): UpsertItemPayload {
  const ext: Record<string, unknown> = {}
  if (form.readOnly) ext.ReadOnly = 1
  if (form.hide) ext.Hide = 1
  if (form.required) ext.Required = 1
  const ph = form.placeholder.trim()
  if (ph) ext.Placeholder = ph
  const unit = form.unit.trim()
  if (unit) ext.Unit = unit
  if (supportsAsr.value) {
    const asrKey = form.asrKey.trim()
    if (asrKey) ext.AsrKey = asrKey
  }
  if (form.controlType === 'TableSheet') {
    const child = form.childSheetCode?.trim()
    if (child) ext.childSheetCode = child
  }
  if (form.controlType === 'Combobox' && form.comboboxPickMode === 'append') {
    ext.ComboboxPickMode = 'append'
  }
  const extKeys = Object.keys(ext)
  return {
    code: form.code.trim(),
    caption: form.caption.trim(),
    controlType: form.controlType,
    sortOrder: form.sortOrder ?? 0,
    groupName: form.groupName.trim() || null,
    mappingCode: form.mappingCode?.trim() || null,
    optionSourceScript: form.optionSourceScript.trim() || null,
    preloadScript: form.preloadScript.trim() || null,
    triggerFields: form.triggerFields.trim() || null,
    uiExpr: form.uiExpr.trim() || null,
    dataExpr: form.dataExpr.trim() || null,
    extProperties: extKeys.length > 0 ? JSON.stringify(ext) : null,
  }
}

async function submit(): Promise<boolean> {
  try {
    await formRef.value?.validate()
  } catch {
    message.warning('请完善表单后再保存')
    return false
  }
  saving.value = true
  try {
    const payload = buildPayload()
    if (props.item == null) {
      await createSheetItem(props.sheetCode, payload)
      message.success('文书项已创建')
    } else {
      await updateSheetItem(props.sheetCode, props.item.code, payload)
      message.success('文书项已更新')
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
    :title="props.item ? '编辑文书项' : '新增文书项'"
    positive-text="保存"
    negative-text="取消"
    :loading="saving"
    style="width: 640px"
    @positive-click="submit"
  >
    <NScrollbar style="max-height: min(62vh, 560px)">
      <NForm
        ref="formRef"
        :model="form"
        :rules="rules"
        label-placement="left"
        label-width="100"
        label-align="right"
        class="item-form"
      >
        <NFormItem label="编码" path="code">
          <NInput v-model:value="form.code" :disabled="props.item != null" />
        </NFormItem>
        <NFormItem label="标题" path="caption">
          <NInput v-model:value="form.caption" />
        </NFormItem>
        <NFormItem label="控件类型" path="controlType">
          <NSelect v-model:value="form.controlType" :options="controlTypeOptions" filterable />
        </NFormItem>
        <NFormItem v-if="isTableSheetItem" label="子文书" path="childSheetCode">
          <NSelect
            v-model:value="form.childSheetCode"
            :options="childSheetOptions"
            filterable
            clearable
            placeholder="选择子文书模板（启用版）"
          />
        </NFormItem>
        <NFormItem v-if="isComboboxItem" label="选择填入">
          <NSelect
            v-model:value="form.comboboxPickMode"
            :options="comboboxPickModeOptions"
            placeholder="从列表选择时如何写入"
          />
        </NFormItem>
        <NFormItem label="分组">
          <NInput v-model:value="form.groupName" placeholder="可选" />
        </NFormItem>
        <NFormItem label="映射代码">
          <NInput
            v-model:value="form.mappingCode"
            clearable
            placeholder="可选保留；抽数走 EXTRACT / Item.<项码>"
          />
        </NFormItem>
        <NFormItem label="排序">
          <NInputNumber v-model:value="form.sortOrder" :min="0" :step="10" class="num" />
        </NFormItem>
        <NFormItem label="选项脚本">
          <NInput
            v-model:value="form.optionSourceScript"
            type="textarea"
            :autosize="{ minRows: 2, maxRows: 6 }"
            placeholder="有值则不用静态选项"
          />
        </NFormItem>
        <NFormItem label="预填脚本">
          <NInput
            v-model:value="form.preloadScript"
            type="textarea"
            :autosize="{ minRows: 2, maxRows: 6 }"
          />
        </NFormItem>
        <NFormItem label="依赖字段">
          <NInput v-model:value="form.triggerFields" placeholder="逗号分隔，可含 $PARAM / $SCORE" />
        </NFormItem>
        <NFormItem label="UI 脚本">
          <NInput
            v-model:value="form.uiExpr"
            type="textarea"
            :autosize="{ minRows: 2, maxRows: 6 }"
          />
        </NFormItem>
        <NFormItem label="数据脚本">
          <NInput
            v-model:value="form.dataExpr"
            type="textarea"
            :autosize="{ minRows: 2, maxRows: 6 }"
          />
        </NFormItem>

        <NDivider title-placement="left">扩展属性</NDivider>

        <NFormItem label="扩展">
          <div class="ext-row">
            <NCheckbox v-model:checked="form.readOnly">只读</NCheckbox>
            <NCheckbox v-model:checked="form.hide">隐藏</NCheckbox>
            <NCheckbox v-model:checked="form.required">必填</NCheckbox>
          </div>
        </NFormItem>
        <NFormItem label="占位提示">
          <NInput v-model:value="form.placeholder" placeholder="为空则用 CE 版式提示" />
        </NFormItem>
        <NFormItem label="单位">
          <NInput v-model:value="form.unit" placeholder="为空则用 CE 后缀文案" />
        </NFormItem>
        <NFormItem v-if="supportsAsr" label="语音关键词">
          <NInput
            v-model:value="form.asrKey"
            placeholder="语音提取用，如：疼痛；为空则用标题去掉末尾单位"
          />
        </NFormItem>
      </NForm>
    </NScrollbar>
  </NModal>
</template>

<style scoped>
.item-form {
  padding-right: 4px;
}

.num {
  width: 160px;
}

.ext-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px 16px;
  width: 100%;
}
</style>
