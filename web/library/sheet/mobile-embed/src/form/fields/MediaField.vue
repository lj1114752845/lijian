<script setup lang="ts">
import { computed, inject, ref, watch } from 'vue'
import { Button, Loading, showImagePreview, showToast } from 'vant'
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
} from '@sheet/core'

import { MOBILE_SHEET_HOST_KEY } from '../mobileSheetHost'
import type { FieldViewModel } from '../useSheetEngine'

const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{ update: [value: string | null, text?: string | null] }>()

const hostRef = inject(MOBILE_SHEET_HOST_KEY, undefined)
const fileInput = ref<HTMLInputElement | null>(null)
const uploading = ref(false)
const pendingName = ref('')
const videoPreviewUrl = ref('')
const videoPosters = ref<Record<string, string>>({})

const controlType = computed(() => String(props.vm.item.controlType))
const isImage = computed(() => isImageControlType(controlType.value))
const isVideo = computed(() => isVideoControlType(controlType.value))
const maxCount = computed(() => readMediaMaxCount(props.vm.item.ext))
const accept = computed(() => mediaAcceptAttr(controlType.value, props.vm.item.ext))
const locked = computed(() => props.readonly === 1 || props.disabled === 1)
const list = computed(() => parseMediaEntries(props.vm.data.value, props.vm.data.text))
const showAdd = computed(() => !locked.value && list.value.length < maxCount.value)

const uploadLabel = computed(() => {
  if (isImage.value) return '上传图片'
  if (isVideo.value) return '上传视频'
  return '上传文件'
})

function kind(): 'Image' | 'Video' | 'File' {
  if (isImage.value) return 'Image'
  if (isVideo.value) return 'Video'
  return 'File'
}

function commit(next: SheetMediaEntry[]): void {
  const packed = serializeMediaEntries(next)
  emit('update', packed.value, packed.text)
}

function urlBasename(url: string): string {
  const slash = url.replace(/\\/g, '/').split('/').pop() || ''
  return slash.split('?')[0] || ''
}

const resolvingNames = ref(false)
watch(
  () => list.value.map((r) => `${r.url}\0${r.name}`).join('|'),
  async () => {
    if (resolvingNames.value || locked.value) return
    const resolve = hostRef?.value?.resolveUploadName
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

function pick(): void {
  fileInput.value?.click()
}

function openPreview(index: number): void {
  const row = list.value[index]
  if (!row) return
  if (isImage.value) {
    showImagePreview({
      images: list.value.map((item) => item.url),
      startPosition: index,
    })
    return
  }
  if (isVideo.value) {
    videoPreviewUrl.value = row.url
  }
}

function closeVideoPreview(): void {
  videoPreviewUrl.value = ''
}

/** 停到开头并画成图片。只 preload=metadata 时，缩略图经常是黑的。 */
function captureVideoPoster(ev: Event, url: string): void {
  const video = ev.target as HTMLVideoElement
  if (!video || videoPosters.value[url]) return
  const draw = () => {
    const w = video.videoWidth
    const h = video.videoHeight
    if (!w || !h) return
    try {
      const canvas = document.createElement('canvas')
      canvas.width = w
      canvas.height = h
      canvas.getContext('2d')?.drawImage(video, 0, 0, w, h)
      videoPosters.value = { ...videoPosters.value, [url]: canvas.toDataURL('image/jpeg', 0.8) }
    } catch {
      // 跨域画布失败时保留已 seek 的 video 元素
    }
  }
  const target = Number.isFinite(video.duration) && video.duration > 0.15 ? 0.05 : 0
  if (video.readyState >= 2 && Math.abs(video.currentTime - target) < 0.02) {
    draw()
    return
  }
  video.addEventListener('seeked', draw, { once: true })
  try {
    video.currentTime = target
  } catch {
    draw()
  }
}

async function onFile(ev: Event): Promise<void> {
  const input = ev.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file || locked.value) return
  if (file.size <= 0) {
    showToast('文件为空，请选择有效文件')
    return
  }
  if (!isImage.value && !isVideo.value) {
    const suffixes = readFileAcceptSuffixes(props.vm.item.ext)
    if (!fileMatchesSuffixes(file.name, suffixes)) {
      showToast('文件类型不支持')
      return
    }
  }
  const upload = hostRef?.value?.uploadFile
  if (!upload) {
    showToast('当前文书不能上传')
    return
  }
  pendingName.value = (file.name || '').trim() || uploadLabel.value
  uploading.value = true
  try {
    const saved = await upload({
      file,
      itemCode: props.vm.code,
      controlType: kind(),
    })
    // value=url、text=原名（优先宿主返回的资源表 fileName）
    const originalName = (saved.name || file.name || '附件').trim() || '附件'
    commit([...list.value, { url: saved.url, name: originalName }])
  } catch (e) {
    showToast(e instanceof Error ? e.message : '上传失败')
  } finally {
    uploading.value = false
    pendingName.value = ''
  }
}

async function removeAt(index: number): Promise<void> {
  const row = list.value[index]
  if (!row) return
  const next = list.value.filter((_, i) => i !== index)
  commit(next)
  const del = hostRef?.value?.deleteUpload
  if (!del) return
  try {
    await del({ url: row.url, name: row.name })
  } catch {
    // 列表已去掉；远端删除失败不挡完成
  }
}
</script>

<template>
  <div class="media">
    <ul v-if="isImage && (list.length || uploading)" class="media-grid">
      <li v-for="(row, i) in list" :key="row.url" class="media-card">
        <button type="button" class="preview" @click="openPreview(i)">
          <img :src="row.url" :alt="row.name" />
        </button>
        <div class="media-caption" :title="row.name">{{ row.name }}</div>
        <button v-if="!locked" type="button" class="media-del" @click="removeAt(i)">删除</button>
      </li>
      <li v-if="uploading" class="media-card">
        <div class="preview uploading-box">
          <Loading type="spinner" size="22px" color="#98a2b3" />
        </div>
        <div class="media-caption" :title="pendingName">{{ pendingName || '上传中' }}</div>
      </li>
    </ul>
    <ul v-else-if="isVideo && (list.length || uploading)" class="media-grid">
      <li v-for="(row, i) in list" :key="row.url" class="media-card">
        <button type="button" class="preview" @click="openPreview(i)">
          <img v-if="videoPosters[row.url]" :src="videoPosters[row.url]" :alt="row.name" />
          <video
            v-else
            :src="row.url"
            muted
            playsinline
            preload="auto"
            @loadeddata="captureVideoPoster($event, row.url)"
          />
        </button>
        <div class="media-caption" :title="row.name">{{ row.name }}</div>
        <button v-if="!locked" type="button" class="media-del" @click="removeAt(i)">删除</button>
      </li>
      <li v-if="uploading" class="media-card">
        <div class="preview uploading-box">
          <Loading type="spinner" size="22px" color="#98a2b3" />
        </div>
        <div class="media-caption" :title="pendingName">{{ pendingName || '上传中' }}</div>
      </li>
    </ul>
    <ul v-else-if="list.length || uploading" class="media-list">
      <li v-for="(row, i) in list" :key="row.url" class="media-row">
        <span class="media-name">{{ row.name }}</span>
        <button v-if="!locked" type="button" class="media-del" @click="removeAt(i)">删除</button>
      </li>
      <li v-if="uploading" class="media-row">
        <Loading type="spinner" size="16px" color="#2080f0" />
        <span class="media-name">{{ pendingName || '上传中' }}</span>
      </li>
    </ul>
    <div v-if="videoPreviewUrl" class="video-mask" @click.self="closeVideoPreview">
      <video :src="videoPreviewUrl" controls autoplay playsinline />
      <button type="button" class="video-close" @click="closeVideoPreview">关闭</button>
    </div>
    <Button
      v-if="showAdd"
      size="small"
      plain
      type="primary"
      :loading="uploading"
      :disabled="uploading"
      @click="pick"
    >
      {{ uploading ? '上传中' : uploadLabel }}
    </Button>
    <input
      ref="fileInput"
      class="media-input"
      type="file"
      :accept="accept"
      @change="onFile"
    />
  </div>
</template>

<style scoped>
.media-grid,
.media-list {
  list-style: none;
  margin: 0 0 8px;
  padding: 0;
}
.media-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.media-card {
  width: 88px;
}
.media-caption {
  margin-top: 4px;
  font-size: 11px;
  line-height: 1.25;
  color: #667085;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  text-align: center;
}
.preview {
  display: block;
  width: 88px;
  height: 88px;
  padding: 0;
  border: 1px solid #e4e7ec;
  border-radius: 8px;
  overflow: hidden;
  background: #0f1720;
}
.uploading-box {
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f2f4f7;
}
.preview img,
.preview video {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
  pointer-events: none;
}
.video-mask {
  position: fixed;
  inset: 0;
  z-index: 3000;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  padding: 16px;
  background: rgba(0, 0, 0, 0.72);
}
.video-mask video {
  width: 100%;
  max-height: 70vh;
  background: #000;
  border-radius: 8px;
}
.video-close {
  border: 0;
  border-radius: 999px;
  padding: 6px 16px;
  background: #fff;
  color: #1d2939;
  font-size: 14px;
}
.media-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 0;
  border-bottom: 1px solid #eef1f4;
}
.media-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 14px;
}
.media-del {
  border: 0;
  background: transparent;
  color: #d03050;
  font-size: 13px;
}
.media-input {
  display: none;
}
</style>
