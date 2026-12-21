<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { NForm, NFormItem, NInput, NInputNumber, NModal, useMessage } from 'naive-ui'
import type { FormInst, FormRules } from 'naive-ui'
import { createRole, updateRole } from '../../api/user'
import type { AccountRealm, RoleVo } from '../../api/user'

const props = defineProps<{
  role: RoleVo | null
  domain: AccountRealm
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
  name: '',
  sortOrder: 0,
  remark: '',
})

const rules: FormRules = {
  code: { required: true, message: '请输入角色编码', trigger: ['blur', 'input'] },
  name: { required: true, message: '请输入角色名称', trigger: ['blur', 'input'] },
}

watch(show, (open) => {
  if (!open) return
  const row = props.role
  form.code = row?.code ?? ''
  form.name = row?.name ?? ''
  form.sortOrder = row?.sortOrder ?? 0
  form.remark = row?.remark || ''
})

async function submit(): Promise<boolean> {
  try {
    await formRef.value?.validate()
  } catch {
    return false
  }
  saving.value = true
  const payload = {
    name: form.name.trim(),
    sortOrder: form.sortOrder,
    remark: form.remark.trim() || null,
  }
  try {
    if (props.role == null) {
      await createRole({
        code: form.code.trim(),
        domain: props.domain,
        ...payload,
      })
      message.success('角色已创建')
    } else {
      await updateRole(props.role.id, payload)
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
    :title="props.role ? '编辑角色' : '新增角色'"
    positive-text="保存"
    negative-text="取消"
    :loading="saving"
    @positive-click="submit"
  >
    <NForm
      ref="formRef"
      :model="form"
      :rules="rules"
      label-placement="left"
      label-width="90"
      label-align="right"
    >
      <NFormItem label="角色编码" path="code">
        <NInput
          v-model:value="form.code"
          :disabled="props.role != null"
          placeholder="如 HEAD_NURSE"
        />
      </NFormItem>
      <NFormItem label="角色名称" path="name">
        <NInput v-model:value="form.name" placeholder="如 护士长" />
      </NFormItem>
      <NFormItem label="排序">
        <NInputNumber v-model:value="form.sortOrder" :min="0" :step="10" class="sort-input" />
      </NFormItem>
      <NFormItem label="备注">
        <NInput v-model:value="form.remark" type="textarea" :rows="2" />
      </NFormItem>
    </NForm>
  </NModal>
</template>

<style scoped>
.sort-input {
  width: 140px;
}
</style>
