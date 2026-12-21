<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { NButton, NCheckbox, NForm, NFormItem, NInput, useMessage } from 'naive-ui'
import type { FormInst, FormRules } from 'naive-ui'
import AppLogo from '../components/AppLogo.vue'
import LoginBackdrop from '../components/LoginBackdrop.vue'
import LoginHero from '../components/LoginHero.vue'
import { fetchCaptcha } from '../api/auth'
import { hasDashView } from '../api/dashPerm'
import { getRememberedAccount } from '../api/rememberAccount'
import { clearSession } from '../api/sessionStore'
import { injectSession } from '../composables/useSession'
import { usePublicBranding } from '../composables/usePublicBranding'

const router = useRouter()
const route = useRoute()
const message = useMessage()
const { signIn } = injectSession()
const { displayName, logoSrc, captchaEnabled, brandingReady, ensureLoaded } = usePublicBranding()

const formRef = ref<FormInst | null>(null)
const submitting = ref(false)
const rememberAccount = ref(true)
const captchaId = ref('')
const captchaImage = ref('')
const captchaLoading = ref(false)

const form = reactive({
  empNo: '',
  password: '',
  captchaCode: '',
})

const rules = computed<FormRules>(() => {
  const base: FormRules = {
    empNo: { required: true, message: '请输入账号', trigger: ['blur', 'input'] },
    password: { required: true, message: '请输入密码', trigger: ['blur', 'input'] },
  }
  if (brandingReady.value && captchaEnabled.value) {
    base.captchaCode = { required: true, message: '请输入验证码', trigger: ['blur', 'input'] }
  }
  return base
})

async function loadCaptcha() {
  if (!captchaEnabled.value) return
  captchaLoading.value = true
  try {
    const vo = await fetchCaptcha()
    captchaId.value = vo.captchaId
    captchaImage.value = `data:image/png;base64,${vo.imageBase64}`
    form.captchaCode = ''
  } catch (error) {
    captchaId.value = ''
    captchaImage.value = ''
    message.error(error instanceof Error ? error.message : '验证码加载失败')
  } finally {
    captchaLoading.value = false
  }
}

function hydrateRemembered() {
  form.password = ''
  form.captchaCode = ''
  const saved = getRememberedAccount()
  if (!saved) {
    form.empNo = ''
    rememberAccount.value = true
    return
  }
  form.empNo = saved
  rememberAccount.value = true
}

async function prepareLoginPage() {
  hydrateRemembered()
  await ensureLoaded(true)
  if (captchaEnabled.value) void loadCaptcha()
}

onMounted(() => {
  document.title = '登录 - 护理大屏'
  void prepareLoginPage()
  if (route.query.reason === 'expired') {
    message.warning('登录已过期，请重新登录')
  }
  if (route.query.reason === 'forbidden') {
    message.error('无护理大屏权限（dash:view）')
  }
})

watch(
  () => route.name,
  (name) => {
    if (name === 'login') void prepareLoginPage()
  },
)

async function submit() {
  await ensureLoaded()
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  if (captchaEnabled.value && !captchaId.value) {
    message.warning('请先获取验证码')
    void loadCaptcha()
    return
  }

  submitting.value = true
  try {
    await signIn(
      form.empNo.trim(),
      form.password,
      rememberAccount.value,
      captchaEnabled.value ? captchaId.value : '',
      captchaEnabled.value ? form.captchaCode.trim() : '',
    )
    if (!hasDashView()) {
      clearSession()
      message.error('该账号无护理大屏权限（dash:view）')
      if (captchaEnabled.value) void loadCaptcha()
      return
    }
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
    await router.replace(redirect.startsWith('/') ? redirect : '/')
  } catch (error) {
    message.error(error instanceof Error ? error.message : '登录失败')
    if (captchaEnabled.value) void loadCaptcha()
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="page">
    <LoginBackdrop />

    <main class="stage">
      <div class="art">
        <LoginHero />
      </div>

      <section class="card" aria-labelledby="login-title">
        <div class="card-brand">
          <AppLogo :src="logoSrc" />
          <div class="card-wordmark">{{ displayName }} · 大屏</div>
        </div>
        <h1 id="login-title">登录</h1>
        <NForm
          ref="formRef"
          :model="form"
          :rules="rules"
          label-placement="left"
          label-width="52"
          label-align="right"
          :show-require-mark="false"
          @submit.prevent="submit"
        >
          <NFormItem label="账号" path="empNo">
            <NInput
              v-model:value="form.empNo"
              placeholder="工号"
              autocomplete="username"
              @keyup.enter="submit"
            />
          </NFormItem>
          <NFormItem label="密码" path="password">
            <NInput
              v-model:value="form.password"
              type="password"
              show-password-on="mousedown"
              placeholder="密码"
              autocomplete="current-password"
              @keyup.enter="submit"
            />
          </NFormItem>
          <NFormItem v-if="brandingReady && captchaEnabled" label="验证" path="captchaCode">
            <div class="captcha-row">
              <NInput
                v-model:value="form.captchaCode"
                maxlength="8"
                placeholder="输入验证码"
                @keyup.enter="submit"
              />
              <button
                type="button"
                class="captcha-img"
                :disabled="captchaLoading"
                title="点击刷新"
                @click="loadCaptcha"
              >
                <img v-if="captchaImage" :src="captchaImage" alt="验证码" />
                <span v-else>{{ captchaLoading ? '加载中' : '点击刷新' }}</span>
              </button>
            </div>
          </NFormItem>
          <div class="remember">
            <NCheckbox v-model:checked="rememberAccount">记住账号</NCheckbox>
          </div>
          <NButton
            type="primary"
            block
            round
            size="large"
            :loading="submitting"
            :disabled="!brandingReady"
            @click="submit"
          >
            进入大屏
          </NButton>
        </NForm>
      </section>
    </main>
  </div>
</template>

<style scoped>
.page {
  position: relative;
  min-height: 100vh;
  background: #fff;
  color: #334155;
  display: flex;
  flex-direction: column;
  --brand: #18a8e8;
  --brand-strong: #128fc9;
  --logo-mark: 40px;
}

.stage {
  position: relative;
  z-index: 1;
  flex: 1;
  display: grid;
  grid-template-columns: minmax(0, 1.05fr) minmax(320px, 420px) minmax(16px, 0.1fr);
  align-items: center;
  gap: 48px;
  padding: 48px 8vw 72px;
}

.art {
  display: flex;
  justify-content: center;
}

.card {
  background: rgba(255, 255, 255, 0.92);
  backdrop-filter: blur(8px);
  border-radius: 12px;
  box-shadow: 0 12px 40px rgba(24, 80, 120, 0.12);
  padding: 28px 32px 32px;
}

.card-brand {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 18px;
}

.card-wordmark {
  font-weight: 800;
  letter-spacing: 0.04em;
  font-size: 18px;
  line-height: 1.2;
  color: var(--brand);
  min-width: 0;
}

.card h1 {
  margin: 0 0 22px;
  font-size: 28px;
  font-weight: 700;
  color: var(--brand);
}

.captcha-row {
  display: flex;
  align-items: stretch;
  gap: 10px;
  width: 100%;
}

.captcha-row :deep(.n-input) {
  flex: 1;
  min-width: 0;
}

.captcha-img {
  flex: 0 0 120px;
  height: 34px;
  padding: 0;
  border: 1px solid #e6eef4;
  border-radius: 3px;
  background: #f4f8fb;
  cursor: pointer;
  overflow: hidden;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #94a3b8;
  font-size: 12px;
}

.captcha-img:disabled {
  cursor: wait;
  opacity: 0.7;
}

.captcha-img img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.remember {
  margin: -4px 0 16px 52px;
}

.card :deep(.n-form-item) {
  margin-bottom: 18px;
}

.card :deep(.n-form-item-label) {
  color: #64748b;
}

.card :deep(.n-input .n-input-wrapper),
.card :deep(.n-base-selection) {
  background: #f4f8fb !important;
}

.card :deep(.n-input),
.card :deep(.n-base-selection) {
  --n-border: 1px solid #e6eef4;
  --n-border-hover: 1px solid var(--brand);
}

.card :deep(.n-button) {
  height: 42px;
  font-size: 15px;
}

@media (max-width: 960px) {
  .stage {
    grid-template-columns: 1fr;
    justify-items: center;
    padding: 32px 20px 48px;
  }

  .art {
    display: none;
  }

  .card {
    width: min(420px, 100%);
  }
}
</style>
