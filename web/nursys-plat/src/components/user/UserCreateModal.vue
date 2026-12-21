<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import {
  NCheckbox,
  NCheckboxGroup,
  NForm,
  NFormItem,
  NInput,
  NModal,
  NSpace,
  useMessage,
} from 'naive-ui'
import type { FormInst, FormRules } from 'naive-ui'
import { createUser } from '../../api/user'
import type { AccountRealm } from '../../api/user'
import type { RoleLookup } from '../../api/lookup'

const props = defineProps<{
  accountRealm: AccountRealm
  enabledRoleOptions: RoleLookup[]
}>()

const show = defineModel<boolean>('show', { default: false })
const emit = defineEmits<{
  created: []
}>()

const message = useMessage()
const formRef = ref<FormInst | null>(null)
const creating = ref(false)
const form = reactive({
  empNo: '',
  name: '',
  roleIds: [] as number[],
})

const rules: FormRules = {
  empNo: { required: true, message: '请输入工号', trigger: ['blur', 'input'] },
  name: { required: true, message: '请输入姓名', trigger: ['blur', 'input'] },
}

watch(show, (open) => {
  if (!open) return
  form.empNo = ''
  form.name = ''
  form.roleIds = []
})

async function submit(): Promise<boolean> {
  try {
    await formRef.value?.validate()
  } catch {
    return false
  }
  creating.value = true
  try {
    await createUser({
      empNo: form.empNo.trim(),
      name: form.name.trim(),
      accountRealm: props.accountRealm,
      defaultDeptId: null,
      roleIds: form.roleIds,
    })
    message.success('账号已创建')
    show.value = false
    emit('created')
    return true
  } catch (error) {
    message.error(error instanceof Error ? error.message : '创建失败')
    return false
  } finally {
    creating.value = false
  }
}
</script>

<template>
  <NModal
    v-model:show="show"
    preset="dialog"
    title="新增账号"
    positive-text="创建"
    negative-text="取消"
    :loading="creating"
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
      <NFormItem label="工号" path="empNo">
        <NInput v-model:value="form.empNo" placeholder="登录账号，如 N1001" />
      </NFormItem>
      <NFormItem label="姓名" path="name">
        <NInput v-model:value="form.name" />
      </NFormItem>
      <NFormItem label="初始密码">
        <span class="profile-hint">由系统按规则生成，创建后请通知本人登录并修改</span>
      </NFormItem>
      <NFormItem label="角色">
        <NCheckboxGroup v-model:value="form.roleIds">
          <NSpace>
            <NCheckbox
              v-for="role in props.enabledRoleOptions"
              :key="role.id"
              :value="role.id"
              :label="role.name"
            />
          </NSpace>
        </NCheckboxGroup>
      </NFormItem>
    </NForm>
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
