<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { NButton, NForm, NFormItem, NInput, NModal, NSpace, useMessage } from 'naive-ui'
import type { FormInst, FormRules } from 'naive-ui'
import { updateUserProfile } from '../../api/user'
import type { UserRow } from '../../api/user'

const props = defineProps<{
  user: UserRow | null
}>()

const show = defineModel<boolean>('show', { default: false })
const emit = defineEmits<{
  saved: []
}>()

const message = useMessage()
const formRef = ref<FormInst | null>(null)
const saving = ref(false)
const form = reactive({
  empNo: '',
  name: '',
})

const rules: FormRules = {
  name: { required: true, message: '请输入姓名', trigger: ['blur', 'input'] },
}

watch(show, (open) => {
  if (!open) return
  form.empNo = props.user?.empNo ?? ''
  form.name = props.user?.name ?? ''
})

async function submit(): Promise<boolean> {
  const target = props.user
  if (!target) return false
  try {
    await formRef.value?.validate()
  } catch {
    return false
  }
  saving.value = true
  try {
    await updateUserProfile(target.id, {
      name: form.name.trim(),
      defaultDeptId: null,
      scopeDeptIds: [],
    })
    message.success('账户信息已更新')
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
    preset="card"
    title="维护账户信息"
    style="width: 560px"
    :mask-closable="false"
  >
    <NForm
      ref="formRef"
      :model="form"
      :rules="rules"
      label-placement="left"
      label-width="90"
      label-align="right"
    >
      <NFormItem label="工号">
        <NInput :value="form.empNo" disabled />
      </NFormItem>
      <NFormItem label="姓名" path="name">
        <NInput v-model:value="form.name" maxlength="100" />
      </NFormItem>
      <div class="profile-hint">平台账号不关联科室、病区，数据范围按全院。</div>
    </NForm>
    <template #footer>
      <NSpace justify="end">
        <NButton @click="show = false">取消</NButton>
        <NButton type="primary" :loading="saving" @click="submit">保存</NButton>
      </NSpace>
    </template>
  </NModal>
</template>

<style scoped>
.profile-hint {
  margin-top: 8px;
  font-size: 12px;
  line-height: 1.4;
  color: var(--color-text-muted);
}
</style>
