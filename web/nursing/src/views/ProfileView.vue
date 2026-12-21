<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import {
  NAvatar,
  NButton,
  NCard,
  NForm,
  NFormItem,
  NInput,
  NSpace,
  NUpload,
  useMessage,
} from 'naive-ui'
import type { FormInst, FormRules, UploadCustomRequestOptions, UploadFileInfo } from 'naive-ui'
import NurseLoading from '../components/NurseLoading.vue'
import { clearAvatar, fetchCurrentUser, setAvatar, updateProfile } from '../api/auth'
import { UPLOAD_CATEGORY_USER_AVATAR, uploadResource } from '../api/upload'
import { injectSession } from '../composables/useSession'
import {
  AVATAR_COMPRESS_OVER_BYTES,
  AVATAR_MAX_PICK_BYTES,
  prepareAvatarFile,
} from '../utils/imageCompress'
import { avatarPath, avatarSrc as toAvatarSrc } from '../utils/avatar'

const message = useMessage()
const { session, patchUser, avatarNonce } = injectSession()
const isReserved = computed(() => Boolean(session.value?.user?.reserved))

const loading = ref(false)
const saving = ref(false)
const uploading = ref(false)
const formRef = ref<FormInst | null>(null)
/** 本地预览（选图后立刻显示），优先于服务器路径 */
const localPreview = ref<string | null>(null)

const form = reactive({
  empNo: '',
  name: '',
  phone: '',
  jobTitle: '',
  email: '',
  defaultDeptName: '',
  avatar: null as string | null,
})

const rules: FormRules = {}

const avatarSrc = computed(() => localPreview.value || toAvatarSrc(form.avatar, avatarNonce.value))
const avatarText = computed(() => (form.name || '护').slice(0, 1))

function onAvatarError() {
  // 坏图时清掉，回退到文字头像
  if (localPreview.value) revokePreview()
  else form.avatar = null
}
function revokePreview() {
  if (localPreview.value?.startsWith('blob:')) {
    URL.revokeObjectURL(localPreview.value)
  }
  localPreview.value = null
}

async function load() {
  loading.value = true
  try {
    const user = await fetchCurrentUser()
    form.empNo = user.empNo
    form.name = user.name
    form.phone = user.phone ?? ''
    form.jobTitle = user.jobTitle ?? ''
    form.email = user.email ?? ''
    form.defaultDeptName = user.defaultDeptName ?? ''
    form.avatar = avatarPath(user.avatar)
    patchUser(user)
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载失败')
  } finally {
    loading.value = false
  }
}

onMounted(load)

async function submit() {
  if (isReserved.value) {
    message.warning('内置超管账户信息不允许修改')
    return
  }
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  saving.value = true
  try {
    const user = await updateProfile({
      phone: form.phone.trim() || null,
      jobTitle: form.jobTitle.trim() || null,
      email: form.email.trim() || null,
    })
    form.avatar = avatarPath(user.avatar)
    patchUser(user)
    message.success('已保存')
  } catch (error) {
    message.error(error instanceof Error ? error.message : '保存失败')
  } finally {
    saving.value = false
  }
}

async function onUpload({ file, onFinish, onError }: UploadCustomRequestOptions) {
  if (isReserved.value) {
    message.warning('内置超管账户信息不允许修改')
    onError()
    return
  }
  const raw = file.file
  if (!raw) {
    onError()
    return
  }
  uploading.value = true
  revokePreview()
  localPreview.value = URL.createObjectURL(raw)
  try {
    if (raw.size > AVATAR_COMPRESS_OVER_BYTES) {
      message.info('图片超过 2MB，正在前端自动压缩…')
    }
    const prepared = await prepareAvatarFile(raw)
    const resource = await uploadResource(UPLOAD_CATEGORY_USER_AVATAR, prepared.file)
    const user = await setAvatar(resource.url)
    const path = avatarPath(user.avatar)
    if (!path?.startsWith('/uploads/')) {
      throw new Error('头像保存失败')
    }
    form.avatar = path
    patchUser(user)
    revokePreview()
    message.success(
      prepared.compressed || raw.size > AVATAR_COMPRESS_OVER_BYTES
        ? '已压缩并保存头像'
        : '头像已更新',
    )
    onFinish()
  } catch (error) {
    revokePreview()
    message.error(error instanceof Error ? error.message : '上传失败')
    onError()
  } finally {
    uploading.value = false
  }
}

function beforeUpload(data: { file: UploadFileInfo }) {
  const raw = data.file.file
  if (!raw) return false
  if (!raw.type.startsWith('image/')) {
    message.warning('请选择图片文件')
    return false
  }
  if (raw.size > AVATAR_MAX_PICK_BYTES) {
    message.warning('图片不能超过 10MB，请换一张较小的图')
    return false
  }
  if (raw.size > AVATAR_COMPRESS_OVER_BYTES) {
    message.info('图片超过 2MB，上传时将自动压缩')
  }
  return true
}

async function onClearAvatar() {
  if (isReserved.value) {
    message.warning('内置超管账户信息不允许修改')
    return
  }
  try {
    const user = await clearAvatar()
    revokePreview()
    form.avatar = null
    patchUser(user)
    message.success('已清除头像')
  } catch (error) {
    message.error(error instanceof Error ? error.message : '操作失败')
  }
}
</script>

<template>
  <NCard :bordered="false" class="page" title="个人资料">
    <NSpin :show="loading" :rotate="false" :size="72">
      <template #icon><NurseLoading :size="72" text="" bare /></template>
      <template #description>加载中…</template>
    <div class="profile">
      <div class="avatar-block">
        <NAvatar
          v-if="avatarSrc"
          :key="`img-${avatarNonce}`"
          round
          :size="88"
          :src="avatarSrc"
          class="avatar"
          @error="onAvatarError"
        />
        <NAvatar
          v-else
          :key="`text-${avatarNonce}`"
          round
          :size="88"
          color="var(--age-color)"
          class="avatar"
        >
          {{ avatarText }}
        </NAvatar>
        <NSpace v-if="!isReserved">
          <NUpload
            :show-file-list="false"
            accept="image/jpeg,image/png,image/webp,image/gif"
            :custom-request="onUpload"
            @before-upload="beforeUpload"
          >
            <NButton size="small" :loading="uploading">上传头像</NButton>
          </NUpload>
          <NButton v-if="form.avatar" size="small" quaternary :disabled="uploading" @click="onClearAvatar">清除</NButton>
        </NSpace>
        <div v-if="isReserved" class="hint">内置超管账户信息不允许修改</div>
      </div>

      <NForm
        ref="formRef"
        class="form"
        :model="form"
        :rules="rules"
        label-placement="left"
        label-width="88"
        require-mark-placement="right-hanging"
      >
        <NFormItem label="工号">
          <NInput :value="form.empNo" disabled />
        </NFormItem>
        <NFormItem label="姓名">
          <NInput :value="form.name" disabled />
        </NFormItem>
        <NFormItem label="默认科室">
          <NInput :value="form.defaultDeptName || '—'" disabled />
        </NFormItem>
        <NFormItem label="手机">
          <NInput v-model:value="form.phone" maxlength="32" placeholder="选填" clearable :disabled="isReserved" />
        </NFormItem>
        <NFormItem label="职称">
          <NInput
            v-model:value="form.jobTitle"
            maxlength="64"
            placeholder="选填，如主管护师"
            clearable
            :disabled="isReserved"
          />
        </NFormItem>
        <NFormItem label="邮箱">
          <NInput v-model:value="form.email" maxlength="128" placeholder="选填" clearable :disabled="isReserved" />
        </NFormItem>
        <NFormItem v-if="!isReserved">
          <NButton type="primary" :loading="saving" @click="submit">保存</NButton>
        </NFormItem>
      </NForm>
    </div>
    </NSpin>
  </NCard>
</template>

<style scoped>
.profile {
  display: flex;
  flex-wrap: wrap;
  gap: 32px;
  max-width: 720px;
}

.avatar-block {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  padding-top: 8px;
  min-width: 140px;
}

.avatar {
  color: var(--color-on-primary) !important;
  font-weight: 700;
  font-size: 32px;
}

.hint {
  font-size: 12px;
  color: var(--color-text-muted);
  text-align: center;
  line-height: 1.4;
  max-width: 140px;
}

.form {
  flex: 1;
  min-width: 280px;
  max-width: 420px;
}
</style>
