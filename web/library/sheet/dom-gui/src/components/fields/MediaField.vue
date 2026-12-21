<script setup lang="ts">
import { computed, inject, ref, watch } from 'vue'
import { NButton, NImage, NSpace, NTag, NUpload, useMessage } from 'naive-ui'
import type { UploadCustomRequestOptions, UploadFileInfo } from 'naive-ui'

import {
  fileMatchesSuffixes,
  isImageControlType,
  isVideoControlType,
  mediaAcceptAttr,
  parseMediaEntries,
  readFileAcceptSuffixes,
  readMediaMaxCount,
  serializeMediaEntries,
  type Flag,
  type SheetMediaEntry,
  type SheetUploadRef,
} from '@sheet/core'

import type { FieldViewModel } from '../../composables/fieldTypes'
import { SHEET_FORM_HOST_KEY } from '../../composables/sheetFormHost'

/** Image / Video / File：value=url(|…)、text=name(|…)；上传由宿主 host.uploadFile */
const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{ update: [value: string | null, text?: string | null] }>()

const hostRef = inject(SHEET_FORM_HOST_KEY, undefined)
const message = useMessage()
const uploading = ref(false)
const pendingName = ref('')
const uploadError = ref('')
const remountTick = ref(0)
const host = computed(() => hostRef?.value)

const controlType = computed(() => String(props.vm.item.controlType))
const isImage = computed(() => isImageControlType(controlType.value))
const isVideo = computed(() => isVideoControlType(controlType.value))
const isFile = computed(() => !isImage.value && !isVideo.value)
const maxCount = computed(() => readMediaMaxCount(props.vm.item.ext))
const accept = computed(() => mediaAcceptAttr(controlType.value, props.vm.item.ext))
const locked = computed(() => props.readonly === 1 || props.disabled === 1)
const list = computed(() => parseMediaEntries(props.vm.data.value, props.vm.data.text))
const canAdd = computed(() => !locked.value && list.value.length < maxCount.value)

const uploadLabel = computed(() => {
  if (isImage.value) return '上传图片'
  if (isVideo.value) return '上传视频'
  return '上传文件'
})

/** 重建上传控件：成功列表变化或失败后清掉残留。不用受控 file-list。 */
const uploadKey = computed(
  () => `${remountTick.value}:${list.value.map((r) => r.url).join('|') || 'empty'}`,
)

function commit(next: SheetMediaEntry[]): void {
  const { value, text } = serializeMediaEntries(next)
  emit('update', value, text)
}

function urlBasename(url: string): string {
  const slash = url.replace(/\\/g, '/').split('/').pop() || ''
  return slash.split('?')[0] || ''
}

/** text 缺失或等于 URL 末段时，按资源表原名补全并回写 text */
const resolvingNames = ref(false)
watch(
  () => list.value.map((r) => `${r.url}\0${r.name}`).join('|'),
  async () => {
    if (resolvingNames.value || locked.value) return
    const resolve = host.value?.resolveUploadName
    if (!resolve || !list.value.length) return
    let changed = false
    const next: SheetMediaEntry[] = []
    for (const row of list.value) {
      const bare = urlBasename(row.url)
      const need = !row.name.trim() || row.name.trim() === bare
      if (!need) {
        next.push(row)
        continue
      }
      const real = (await resolve(row.url))?.trim() || ''
      if (real && real !== row.name) {
        next.push({ url: row.url, name: real })
        changed = true
      } else {
        next.push(row)
      }
    }
    if (!changed) return
    resolvingNames.value = true
    try {
      commit(next)
    } finally {
      resolvingNames.value = false
    }
  },
  { flush: 'post' },
)

function bumpRemount(): void {
  remountTick.value += 1
}

function beforeUpload(data: { file: UploadFileInfo }): boolean | Promise<boolean> {
  const raw = data.file.file
  const name = data.file.name || raw?.name || ''
  const mime = data.file.type || raw?.type || ''
  if (raw && raw.size <= 0) {
    const msg = '文件为空，请选择有效文件'
    uploadError.value = msg
    message.warning(msg)
    return false
  }
  if (isImage.value) {
    if (mime && !mime.startsWith('image/')) {
      message.warning('请选择图片文件')
      return false
    }
    return true
  }
  if (isVideo.value) {
    if (mime && !mime.startsWith('video/')) {
      message.warning('请选择视频文件')
      return false
    }
    return true
  }
  const suffixes = readFileAcceptSuffixes(props.vm.item.ext)
  if (!fileMatchesSuffixes(name, suffixes)) {
    message.warning(`仅支持：${suffixes.join(' ')}`)
    return false
  }
  return true
}

async function customRequest(options: UploadCustomRequestOptions): Promise<void> {
  const file = options.file.file
  if (!file) {
    const msg = '未读到本地文件，请重选'
    uploadError.value = msg
    message.error(msg)
    options.onError()
    bumpRemount()
    return
  }
  if (file.size <= 0) {
    const msg = '文件为空，请选择有效文件'
    uploadError.value = msg
    message.warning(msg)
    options.onError()
    bumpRemount()
    return
  }
  const upload = host.value?.uploadFile
  if (!upload) {
    message.error('宿主未提供上传（host.uploadFile）')
    options.onError()
    bumpRemount()
    return
  }
  if (list.value.length >= maxCount.value) {
    message.warning(`最多上传 ${maxCount.value} 个`)
    options.onError()
    bumpRemount()
    return
  }
  pendingName.value = (file.name || '').trim() || uploadLabel.value
  uploading.value = true
  uploadError.value = ''
  try {
    const uploaded: SheetUploadRef = await upload({
      file,
      itemCode: props.vm.code,
      controlType: controlType.value as 'Image' | 'Video' | 'File',
    })
    const url = String(uploaded.url ?? '').trim()
    if (!url) throw new Error('上传未返回 url')
    // value=url、text=原名：优先宿主返回名（资源表 fileName），勿用 URL 落盘名
    const name = String(uploaded.name || file.name || '附件').trim() || '附件'
    commit([...list.value, { url, name }])
    options.onFinish()
  } catch (e) {
    options.onError()
    const msg = e instanceof Error ? e.message : '上传失败'
    uploadError.value = msg
    message.error(msg)
    bumpRemount()
  } finally {
    uploading.value = false
    pendingName.value = ''
  }
}

async function removeAt(index: number): Promise<void> {
  if (locked.value) return
  if (index < 0 || index >= list.value.length) return
  const row = list.value[index]!
  try {
    await host.value?.deleteUpload?.({ url: row.url, name: row.name })
  } catch {
    /* 远端删失败仍允许本地移除 */
  }
  commit(list.value.filter((_, i) => i !== index))
  uploadError.value = ''
}
</script>

<template>
  <div class="media-field">
    <n-upload
      v-if="canAdd"
      :key="uploadKey"
      :accept="accept"
      :multiple="maxCount > 1"
      :max="1"
      :disabled="locked"
      :show-file-list="false"
      list-type="text"
      :custom-request="customRequest"
      :on-before-upload="beforeUpload"
    >
      <n-button size="small" :loading="uploading" :disabled="locked || uploading">
        {{ uploading ? '上传中' : uploadLabel }}
      </n-button>
    </n-upload>
    <div v-if="uploading && isImage" class="thumb">
      <div class="uploading-box">
        <span class="upload-spin" />
      </div>
      <div class="thumb-name" :title="pendingName">{{ pendingName || '上传中' }}</div>
    </div>
    <div v-else-if="uploading" class="uploading-row">
      <span class="upload-spin" />
      <span class="uploading-name" :title="pendingName">{{ pendingName || '上传中' }}</span>
    </div>
    <div v-if="uploadError" class="upload-error">{{ uploadError }}</div>

    <n-space v-if="isImage && list.length" class="thumbs" :size="8">
      <div v-for="(r, i) in list" :key="r.url" class="thumb">
        <n-image
          :src="r.url"
          :alt="r.name"
          width="72"
          height="72"
          object-fit="cover"
          class="thumb-img"
        />
        <div class="thumb-name" :title="r.name">{{ r.name }}</div>
        <n-button
          v-if="!locked"
          size="tiny"
          quaternary
          type="error"
          class="thumb-del"
          @click="removeAt(i)"
        >
          删
        </n-button>
      </div>
    </n-space>

    <n-space v-if="isVideo && list.length" class="thumbs" :size="8" vertical>
      <div v-for="(r, i) in list" :key="r.url" class="video-row">
        <video class="video-preview" :src="r.url" controls preload="metadata" />
        <div class="video-meta">
          <n-tag size="small">{{ r.name }}</n-tag>
          <n-button
            v-if="!locked"
            size="tiny"
            quaternary
            type="error"
            @click="removeAt(i)"
          >
            删除
          </n-button>
        </div>
      </div>
    </n-space>

    <n-space v-if="isFile && list.length" class="file-rows" :size="6" vertical>
      <div v-for="(r, i) in list" :key="r.url" class="file-row">
        <a class="file-name" :href="r.url" target="_blank" rel="noopener">{{ r.name }}</a>
        <n-button
          v-if="!locked"
          size="tiny"
          quaternary
          type="error"
          @click="removeAt(i)"
        >
          删除
        </n-button>
      </div>
    </n-space>

    <div v-if="!canAdd && !list.length && locked" class="empty">—</div>
  </div>
</template>

<style scoped>
.media-field {
  width: 100%;
}

.upload-error {
  margin-top: 6px;
  color: #d03050;
  font-size: 12px;
}

.uploading-box {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 72px;
  height: 72px;
  border: 1px dashed var(--sheet-border, #e0e0e6);
  border-radius: 4px;
  background: #f8f9fb;
}

.uploading-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
}

.uploading-name {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13px;
  color: var(--sheet-text-muted, #667085);
}

.upload-spin {
  width: 16px;
  height: 16px;
  border: 2px solid #d0d5dd;
  border-top-color: var(--sheet-primary, #2080f0);
  border-radius: 50%;
  animation: sheet-upload-spin 0.8s linear infinite;
  flex: none;
}

@keyframes sheet-upload-spin {
  to {
    transform: rotate(360deg);
  }
}

.thumbs {
  margin-top: 8px;
  flex-wrap: wrap;
}

.thumb {
  position: relative;
  width: 72px;
}

.thumb-img {
  border-radius: 4px;
  border: 1px solid var(--sheet-border, #e0e0e6);
  display: block;
}

.thumb-name {
  margin-top: 4px;
  max-width: 72px;
  font-size: 11px;
  line-height: 1.25;
  color: var(--sheet-text-muted, #667085);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  text-align: center;
}

.thumb-del {
  margin-top: 2px;
}

.video-row {
  width: 100%;
  max-width: 360px;
}

.video-preview {
  width: 100%;
  max-height: 200px;
  border-radius: 4px;
  background: #000;
}

.video-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 4px;
}

.file-rows {
  margin-top: 8px;
  width: 100%;
}

.file-row {
  display: flex;
  align-items: center;
  gap: 8px;
  max-width: 100%;
}

.file-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--sheet-primary, #2080f0);
  font-size: 13px;
}

.empty {
  color: var(--sheet-text-muted, #999);
  font-size: 13px;
}
</style>
