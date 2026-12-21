<script setup lang="ts">
import { h, onMounted, reactive, ref } from 'vue'
import {
  NButton,
  NDataTable,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NModal,
  NSelect,
  NSpace,
  NSwitch,
  NTag,
  NUpload,
  useMessage,
  type UploadCustomRequestOptions,
} from 'naive-ui'
import type { DataTableColumns, SelectOption } from 'naive-ui'
import {
  APP_RELEASE_OPTIONS,
  createAppRelease,
  deleteAppRelease,
  listAppReleases,
  publishAppRelease,
  updateAppRelease,
  type AppRelease,
} from '../api/appReleases'
import { ApiError } from '../api/http'
import { UPLOAD_CATEGORY_APP_APK, uploadResource } from '../api/upload'
import ConfirmDeleteButton from '../components/ConfirmDeleteButton.vue'

const message = useMessage()
const loading = ref(false)
const rows = ref<AppRelease[]>([])
const uploading = ref(false)

const show = ref(false)
const saving = ref(false)
const editingId = ref<number | null>(null)
const form = reactive({
  appId: 'mob_nur_qc',
  versionName: '',
  versionCode: 1 as number,
  forceUpdate: false,
  apkUrl: '',
  changelog: '',
  publish: true,
})

const appOptions: SelectOption[] = APP_RELEASE_OPTIONS.map((o) => ({
  label: o.label,
  value: o.value,
}))

async function load() {
  loading.value = true
  try {
    rows.value = await listAppReleases()
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editingId.value = null
  form.appId = 'mob_nur_qc'
  form.versionName = ''
  form.versionCode = 1
  form.forceUpdate = false
  form.apkUrl = ''
  form.changelog = ''
  form.publish = true
  show.value = true
}

function openEdit(row: AppRelease) {
  editingId.value = row.id
  form.appId = row.appId
  form.versionName = row.versionName
  form.versionCode = row.versionCode
  form.forceUpdate = row.forceUpdate
  form.apkUrl = row.apkUrl
  form.changelog = row.changelog || ''
  form.publish = row.published
  show.value = true
}

async function onUpload({ file, onFinish, onError }: UploadCustomRequestOptions) {
  const raw = file.file
  if (!raw) {
    onError()
    return
  }
  const name = (raw.name || '').toLowerCase()
  if (!name.endsWith('.apk')) {
    message.warning('请选择 .apk 文件')
    onError()
    return
  }
  uploading.value = true
  try {
    const res = await uploadResource(UPLOAD_CATEGORY_APP_APK, raw)
    form.apkUrl = res.url
    message.success('APK 已上传')
    onFinish()
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '上传失败')
    onError()
  } finally {
    uploading.value = false
  }
}

async function onSave() {
  const versionName = form.versionName.trim()
  if (!versionName) {
    message.warning('请填写版本名')
    return
  }
  if (!form.versionCode || form.versionCode <= 0) {
    message.warning('versionCode 须为正整数（对应 pubspec +N）')
    return
  }
  if (!form.apkUrl.trim()) {
    message.warning('请先上传 APK')
    return
  }
  saving.value = true
  try {
    const body = {
      appId: form.appId,
      platform: 'ANDROID',
      versionName,
      versionCode: form.versionCode,
      forceUpdate: form.forceUpdate,
      apkUrl: form.apkUrl.trim(),
      changelog: form.changelog.trim() || null,
      publish: form.publish,
    }
    if (editingId.value == null) {
      await createAppRelease(body)
      message.success('已创建')
    } else {
      await updateAppRelease(editingId.value, body)
      message.success('已保存')
    }
    show.value = false
    await load()
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}

async function onTogglePublish(row: AppRelease) {
  try {
    await publishAppRelease(row.id, !row.published)
    message.success(row.published ? '已下架' : '已发布')
    await load()
  } catch (e) {
    message.error(e instanceof Error ? e.message : '操作失败')
  }
}

async function onDelete(row: AppRelease) {
  try {
    await deleteAppRelease(row.id)
    message.success('已删除')
    await load()
  } catch (e) {
    message.error(e instanceof Error ? e.message : '删除失败')
  }
}

function appLabel(appId: string): string {
  return APP_RELEASE_OPTIONS.find((o) => o.value === appId)?.label || appId
}

const columns: DataTableColumns<AppRelease> = [
  {
    title: 'App',
    key: 'appId',
    width: 180,
    render: (r) => appLabel(r.appId),
  },
  { title: '版本名', key: 'versionName', width: 100 },
  { title: 'versionCode', key: 'versionCode', width: 110 },
  {
    title: '强制',
    key: 'forceUpdate',
    width: 64,
    render: (r) =>
      h(NTag, { size: 'small', type: r.forceUpdate ? 'error' : 'default', bordered: false }, () =>
        r.forceUpdate ? '是' : '否',
      ),
  },
  {
    title: '状态',
    key: 'published',
    width: 80,
    render: (r) =>
      h(
        NTag,
        { size: 'small', type: r.published ? 'success' : 'warning', bordered: false },
        () => (r.published ? '已发布' : '草稿'),
      ),
  },
  {
    title: '说明',
    key: 'changelog',
    minWidth: 160,
    ellipsis: { tooltip: true },
    render: (r) => r.changelog || '—',
  },
  {
    title: '操作',
    key: 'op',
    width: 220,
    render: (r) =>
      h(NSpace, { size: 4 }, () => [
        h(NButton, { size: 'small', quaternary: true, onClick: () => openEdit(r) }, () => '编辑'),
        h(
          NButton,
          { size: 'small', quaternary: true, type: 'primary', onClick: () => void onTogglePublish(r) },
          () => (r.published ? '下架' : '发布'),
        ),
        h(ConfirmDeleteButton, {
          content: `删除 ${appLabel(r.appId)} ${r.versionName}（${r.versionCode}）？`,
          onConfirm: () => void onDelete(r),
        }),
      ]),
  },
]

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="page">
    <div class="toolbar">
      <div class="title">移动端版本</div>
      <NSpace>
        <NButton size="small" type="primary" @click="openCreate">新建发版</NButton>
        <NButton size="small" :loading="loading" @click="load">刷新</NButton>
      </NSpace>
    </div>
    <p class="hint">
      仅 Android。上传 APK 后发布，App 启动时拉取
      <code>/api/public/app-releases/latest</code>
      ；以 versionCode（pubspec 的 +N）比较。强制更新不可跳过。安装包走
      <code>/uploads/...</code>
      。
    </p>
    <div class="body">
      <NDataTable
        :loading="loading"
        :columns="columns"
        :data="rows"
        :row-key="(r: AppRelease) => r.id"
        :bordered="false"
        size="small"
        flex-height
      />
    </div>

    <NModal
      v-model:show="show"
      preset="card"
      :title="editingId == null ? '新建发版' : '编辑发版'"
      style="width: min(560px, 96vw)"
    >
      <NForm label-placement="left" label-width="110">
        <NFormItem label="App" required>
          <NSelect v-model:value="form.appId" :options="appOptions" :disabled="editingId != null" />
        </NFormItem>
        <NFormItem label="版本名" required>
          <NInput v-model:value="form.versionName" placeholder="如 1.0.1" />
        </NFormItem>
        <NFormItem label="versionCode" required>
          <NInputNumber
            v-model:value="form.versionCode"
            :min="1"
            :disabled="editingId != null"
            style="width: 100%"
          />
        </NFormItem>
        <NFormItem label="APK" required>
          <NSpace vertical style="width: 100%">
            <NUpload
              :show-file-list="false"
              accept=".apk,application/vnd.android.package-archive"
              :custom-request="onUpload"
            >
              <NButton size="small" :loading="uploading">选择 APK 上传</NButton>
            </NUpload>
            <NInput v-model:value="form.apkUrl" readonly placeholder="上传后自动填入 /uploads/..." />
          </NSpace>
        </NFormItem>
        <NFormItem label="强制更新">
          <NSwitch v-model:value="form.forceUpdate" />
        </NFormItem>
        <NFormItem label="立即发布">
          <NSwitch v-model:value="form.publish" />
        </NFormItem>
        <NFormItem label="更新说明">
          <NInput v-model:value="form.changelog" type="textarea" :rows="3" />
        </NFormItem>
      </NForm>
      <template #footer>
        <NSpace justify="end">
          <NButton @click="show = false">取消</NButton>
          <NButton type="primary" :loading="saving" @click="onSave">保存</NButton>
        </NSpace>
      </template>
    </NModal>
  </div>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  overflow: hidden;
  background: var(--color-surface);
}
.toolbar {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 48px;
  padding: 0 16px;
  border-bottom: 1px solid var(--color-border);
}
.title {
  font-size: 14px;
  font-weight: 700;
}
.hint {
  flex-shrink: 0;
  margin: 0;
  padding: 8px 16px;
  font-size: 12px;
  color: var(--color-text-muted);
  border-bottom: 1px solid var(--color-border);
  line-height: 1.5;
}
.body {
  flex: 1 1 auto;
  min-height: 0;
  height: 0;
  padding: 12px 16px 16px;
  display: flex;
  flex-direction: column;
}
.body > .n-data-table {
  flex: 1;
  height: 100%;
}
</style>
