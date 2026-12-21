<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { NButton, NCard, NForm, NFormItem, NInput, useMessage } from 'naive-ui'
import type { FormInst, FormRules } from 'naive-ui'
import { changePassword } from '../api/auth'
import { injectSession } from '../composables/useSession'

const message = useMessage()
const { session } = injectSession()
const isReserved = computed(() => Boolean(session.value?.user?.reserved))
const pwdSaving = ref(false)
const pwdFormRef = ref<FormInst | null>(null)

const pwdForm = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: '',
})

const pwdRules: FormRules = {
  oldPassword: { required: true, message: '请输入旧密码', trigger: ['blur', 'input'] },
  newPassword: [
    { required: true, message: '请输入新密码', trigger: ['blur', 'input'] },
    {
      validator: (_r, v: string) => {
        const s = (v ?? '').trim()
        if (s.length < 6 || s.length > 64) return new Error('新密码长度 6-64 位')
        return true
      },
      trigger: ['blur', 'input'],
    },
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: ['blur', 'input'] },
    {
      validator: (_r, v: string) => {
        if ((v ?? '') !== pwdForm.newPassword) return new Error('两次输入的新密码不一致')
        return true
      },
      trigger: ['blur', 'input'],
    },
  ],
}

async function submitPassword() {
  if (isReserved.value) {
    message.warning('内置超管不允许修改密码')
    return
  }
  try {
    await pwdFormRef.value?.validate()
  } catch {
    return
  }
  const oldPwd = pwdForm.oldPassword
  const newPwd = pwdForm.newPassword.trim()
  if (oldPwd === newPwd) {
    message.warning('新密码不能与旧密码相同')
    return
  }
  pwdSaving.value = true
  try {
    await changePassword(oldPwd, newPwd)
    pwdForm.oldPassword = ''
    pwdForm.newPassword = ''
    pwdForm.confirmPassword = ''
    message.success('密码已修改')
  } catch (error) {
    message.error(error instanceof Error ? error.message : '修改密码失败')
  } finally {
    pwdSaving.value = false
  }
}
</script>

<template>
  <NCard :bordered="false" class="page" title="修改密码">
    <p v-if="isReserved" class="pwd-hint">内置超管不允许修改密码。</p>
    <template v-else>
      <NForm
        ref="pwdFormRef"
        class="pwd-form"
        :model="pwdForm"
        :rules="pwdRules"
        label-placement="left"
        label-width="88"
        require-mark-placement="right-hanging"
      >
        <NFormItem label="旧密码" path="oldPassword">
          <NInput
            v-model:value="pwdForm.oldPassword"
            type="password"
            show-password-on="click"
            maxlength="64"
            placeholder="当前登录密码"
            autocomplete="current-password"
          />
        </NFormItem>
        <NFormItem label="新密码" path="newPassword">
          <NInput
            v-model:value="pwdForm.newPassword"
            type="password"
            show-password-on="click"
            maxlength="64"
            placeholder="6-64 位"
            autocomplete="new-password"
          />
        </NFormItem>
        <NFormItem label="确认密码" path="confirmPassword">
          <NInput
            v-model:value="pwdForm.confirmPassword"
            type="password"
            show-password-on="click"
            maxlength="64"
            placeholder="再次输入新密码"
            autocomplete="new-password"
          />
        </NFormItem>
        <NFormItem>
          <NButton type="primary" :loading="pwdSaving" @click="submitPassword">修改密码</NButton>
        </NFormItem>
      </NForm>
      <div class="pwd-hint">修改成功后，其它已登录设备需重新登录。</div>
    </template>
  </NCard>
</template>

<style scoped>
.pwd-form {
  max-width: 420px;
}

.pwd-hint {
  margin-top: 4px;
  font-size: 12px;
  color: var(--color-text-muted);
}
</style>
