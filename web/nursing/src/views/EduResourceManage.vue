<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  NButton,
  NCard,
  NEmpty,
  NModal,
  NScrollbar,
  NSpace,
  NSpin,
  NTag,
  NText,
  NUpload,
  useDialog,
  useMessage,
} from 'naive-ui'
import type { UploadCustomRequestOptions, UploadFileInfo } from 'naive-ui'
import { ApiError } from '../api/http'
import {
  deleteUploadResource,
  listUploadResources,
  uploadResource,
  UPLOAD_CATEGORY_DASH_EDU,
  type UploadResourceVo,
} from '../api/upload'
import NurseLoading from '../components/NurseLoading.vue'

const message = useMessage()
const dialog = useDialog()

const loading = ref(false)
const uploading = ref(false)
const rows = ref<UploadResourceVo[]>([])
const previewOpen = ref(false)
const previewRow = ref<UploadResourceVo | null>(null)

const countLabel = computed(() => `共 ${rows.value.length} 个资源`)
const previewIsVideo = computed(() => (previewRow.value ? isVideo(previewRow.value) : false))

async function loadRows() {
  loading.value = true
  try {
    rows.value = await listUploadResources(UPLOAD_CATEGORY_DASH_EDU)
  } catch (e) {
    rows.value = []
    message.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function formatSize(n: number): string {
  if (n < 1024) return `${n} B`
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`
  return `${(n / (1024 * 1024)).toFixed(1)} MB`
}

function isVideo(row: UploadResourceVo): boolean {
  return row.contentType.toLowerCase().startsWith('video/')
}

function beforeUpload(data: { file: UploadFileInfo }): boolean {
  const f = data.file.file
  if (!f) return false
  const ok =
    f.type.startsWith('image/') ||
    f.type.startsWith('video/') ||
    /\.(jpe?g|png|webp|gif|mp4|webm)$/i.test(f.name)
  if (!ok) {
    message.warning('仅支持图片或 mp4/webm 视频')
    return false
  }
  if (f.size > 80 * 1024 * 1024) {
    message.warning('单文件不能超过 80MB')
    return false
  }
  return true
}

async function customRequest(options: UploadCustomRequestOptions) {
  const file = options.file.file
  if (!file) {
    options.onError()
    return
  }
  uploading.value = true
  try {
    await uploadResource(UPLOAD_CATEGORY_DASH_EDU, file)
    options.onFinish()
    message.success('已上传')
    await loadRows()
  } catch (e) {
    options.onError()
    message.error(e instanceof ApiError ? e.message : '上传失败')
  } finally {
    uploading.value = false
  }
}

function openPreview(row: UploadResourceVo) {
  previewRow.value = row
  previewOpen.value = true
}

function closePreview() {
  previewOpen.value = false
  previewRow.value = null
}

function onDelete(row: UploadResourceVo) {
  dialog.warning({
    title: '删除资源',
    content: `确认删除「${row.fileName}」？大屏布局若仍引用该资源，展示将失效。`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        await deleteUploadResource(row.id)
        if (previewRow.value?.id === row.id) closePreview()
        message.success('已删除')
        await loadRows()
      } catch (e) {
        message.error(e instanceof ApiError ? e.message : '删除失败')
      }
    },
  })
}

onMounted(() => {
  void loadRows()
})
</script>

<template>
  <div class="page">
    <NCard size="small" :bordered="false" class="toolbar">
      <NSpace align="center" justify="space-between" wrap>
        <NSpace align="center" :size="12">
          <NText strong>宣教资源</NText>
          <NText depth="3" style="font-size: 12px">{{ countLabel }} · 供大屏宣教面板引用</NText>
        </NSpace>
        <NSpace>
          <NButton size="small" secondary :loading="loading" @click="loadRows">刷新</NButton>
          <NUpload
            :custom-request="customRequest"
            :show-file-list="false"
            :disabled="uploading"
            accept="image/*,video/mp4,video/webm,.jpg,.jpeg,.png,.webp,.gif,.mp4,.webm"
            :multiple="true"
            :input-props="{
              'data-test': 'edu-upload-input',
              style: 'position:fixed;left:0;top:0;width:1px;height:1px;opacity:0;',
            } as any"
            data-test="edu-upload"
            @before-upload="beforeUpload"
          >
            <NButton size="small" type="primary" :loading="uploading">上传图片/视频</NButton>
          </NUpload>
        </NSpace>
      </NSpace>
    </NCard>

    <div class="list-pane">
      <NScrollbar class="list-scroll">
        <NSpin :show="loading" class="list-spin" :rotate="false" :size="72">
          <template #icon><NurseLoading :size="72" text="" bare /></template>
          <template #description>加载中…</template>
          <div v-if="rows.length" class="grid">
            <div
              v-for="row in rows"
              :key="row.id"
              class="card"
              role="button"
              tabindex="0"
              @click="openPreview(row)"
              @keydown.enter.prevent="openPreview(row)"
            >
              <div class="preview">
                <video v-if="isVideo(row)" :src="row.url" muted playsinline preload="metadata" />
                <img v-else :src="row.url" :alt="row.fileName" />
                <NTag size="tiny" class="kind" :type="isVideo(row) ? 'info' : 'success'">
                  {{ isVideo(row) ? '视频' : '图片' }}
                </NTag>
              </div>
              <div class="meta">
                <div class="name" :title="row.fileName">{{ row.fileName }}</div>
                <div class="sub">
                  <span>{{ formatSize(row.sizeBytes) }}</span>
                  <span v-if="row.wardCode">· {{ row.wardCode }}</span>
                </div>
                <NButton size="tiny" quaternary type="error" @click.stop="onDelete(row)">删除</NButton>
              </div>
            </div>
          </div>
          <NEmpty v-else description="暂无宣教素材，请上传图片或视频" style="padding: 48px 0" />
        </NSpin>
      </NScrollbar>
    </div>

    <NModal
      v-model:show="previewOpen"
      preset="card"
      :title="previewRow?.fileName || '预览'"
      style="width: min(920px, 94vw)"
      :bordered="false"
      :segmented="{ content: true }"
      @after-leave="previewRow = null"
    >
      <div v-if="previewRow" class="preview-body">
        <video
          v-if="previewIsVideo"
          :key="previewRow.id"
          class="preview-media"
          :src="previewRow.url"
          controls
          playsinline
          autoplay
        />
        <img
          v-else
          class="preview-media"
          :src="previewRow.url"
          :alt="previewRow.fileName"
        />
      </div>
      <template #footer>
        <NSpace justify="space-between" style="width: 100%">
          <NText depth="3" style="font-size: 12px">
            {{ previewRow ? formatSize(previewRow.sizeBytes) : '' }}
            <template v-if="previewRow?.wardCode"> · {{ previewRow.wardCode }}</template>
          </NText>
          <NButton @click="closePreview">关闭</NButton>
        </NSpace>
      </template>
    </NModal>
  </div>
</template>

<style scoped>
.page {
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
  overflow: hidden;
  box-sizing: border-box;
}

.toolbar {
  flex: 0 0 auto;
  background: var(--color-surface);
}

.list-pane {
  flex: 1 1 auto;
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

/* Naive 滚动条，不用浏览器原生条 */
.list-scroll {
  flex: 1;
  min-height: 0;
  height: 100%;
}

.list-scroll :deep(.n-scrollbar-container) {
  max-height: 100%;
}

.list-spin {
  min-height: 120px;
}

.list-spin :deep(.n-spin-container),
.list-spin :deep(.n-spin-content) {
  min-height: inherit;
}

.grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
  gap: 12px;
  padding: 2px 2px 16px;
}

.card {
  border: 1px solid var(--color-border);
  border-radius: var(--card-radius, 8px);
  overflow: hidden;
  background: var(--color-surface);
  box-shadow: 0 6px 16px var(--card-shadow);
  color: var(--color-text);
  display: flex;
  flex-direction: column;
  cursor: pointer;
}

.card:hover {
  border-color: var(--mix-color-primary-45-color-border);
}

.card:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: 2px;
}

.preview {
  position: relative;
  aspect-ratio: 16 / 10;
  background: var(--mix-color-text-10-color-surface);
  overflow: hidden;
}

.preview img,
.preview video {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.kind {
  position: absolute;
  top: 6px;
  left: 6px;
}

.meta {
  padding: 8px 10px 10px;
  display: flex;
  flex-direction: column;
  gap: 4px;
  background: var(--color-surface);
}

.name {
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sub {
  font-size: 12px;
  color: var(--color-text-muted);
}

.preview-body {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 200px;
  max-height: min(72vh, 640px);
  background: var(--mix-color-text-6-color-surface);
  border-radius: 8px;
  overflow: hidden;
}

.preview-media {
  display: block;
  max-width: 100%;
  max-height: min(72vh, 640px);
  object-fit: contain;
}
</style>
