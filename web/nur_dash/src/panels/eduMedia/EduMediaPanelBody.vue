<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import type { EduMediaItem, EduMediaPanelConfig } from './types'

const props = defineProps<{
  config: EduMediaPanelConfig
}>()

const index = ref(0)
let timer: ReturnType<typeof setTimeout> | null = null
const videoRef = ref<HTMLVideoElement | null>(null)
/** 本页会话：用户点过开声后，后续视频默认有声 */
const soundUnlocked = ref(false)
/** 浏览器拦了有声自动播时，显示「点击开启声音」 */
const needUnmuteHint = ref(false)

const items = computed(() => props.config.items ?? [])
const current = computed(() => {
  if (!items.value.length) return null
  const i = ((index.value % items.value.length) + items.value.length) % items.value.length
  return items.value[i] ?? null
})

/** contentType 或后缀均可识别，避免误走图片间隔 */
function isVideoItem(item: EduMediaItem | null | undefined): boolean {
  if (!item) return false
  const ct = (item.contentType ?? '').toLowerCase()
  if (ct.startsWith('video/')) return true
  const name = `${item.fileName ?? ''} ${item.url ?? ''}`.toLowerCase()
  return /\.(mp4|webm|ogg)(\?|#|$)/.test(name)
}

const isVideo = computed(() => isVideoItem(current.value))
const preferMuted = computed(() => props.config.muted === true)

const objectFit = computed(() => (props.config.fit === 'cover' ? 'cover' : 'contain'))

function clearTimer() {
  if (timer != null) {
    clearTimeout(timer)
    timer = null
  }
}

function goNext() {
  if (items.value.length <= 1) return
  index.value = (index.value + 1) % items.value.length
}

function scheduleImageNext() {
  clearTimer()
  if (items.value.length <= 1) return
  const sec = Math.max(2, Math.round(props.config.intervalSec || 8))
  timer = setTimeout(() => goNext(), sec * 1000)
}

/** 连续加载失败计数：累计到 items.length（一圈都坏）即停住，避免 error→切图→error 活锁 */
let consecutiveImageErrors = 0

/** 图片加载完成才开始计间隔；晚到的 load 若已切走则忽略 */
function onImageReady(resourceId: string) {
  const cur = current.value
  if (!cur || cur.resourceId !== resourceId) return
  if (isVideoItem(cur)) return
  consecutiveImageErrors = 0
  scheduleImageNext()
}

/** 图片加载失败：切下一张；若一圈全部失败则停住，避免坏图无限快速轮转 */
function onImageError(resourceId: string) {
  const cur = current.value
  if (!cur || cur.resourceId !== resourceId) return
  if (isVideoItem(cur)) return
  clearTimer()
  consecutiveImageErrors += 1
  if (items.value.length <= 1) return
  if (consecutiveImageErrors >= items.value.length) return
  goNext()
}

/** 视频播完立即切下一张，不走 intervalSec */
function onVideoEnded() {
  clearTimer()
  needUnmuteHint.value = false
  if (items.value.length <= 1) {
    void tryPlayVideo()
    return
  }
  goNext()
}

function onVideoError() {
  clearTimer()
  needUnmuteHint.value = false
  if (items.value.length <= 1) return
  goNext()
}

async function tryPlayVideo() {
  await nextTick()
  const el = videoRef.value
  if (!el || !isVideo.value) return
  needUnmuteHint.value = false
  el.currentTime = 0
  if (preferMuted.value) {
    el.muted = true
    try {
      await el.play()
    } catch {
      /* 静音仍失败则等下次切换 */
    }
    return
  }
  try {
    el.muted = false
    el.volume = 1
    await el.play()
    soundUnlocked.value = true
  } catch {
    // 无用户手势时浏览器常拦有声自动播：先静音播起来，再提示点一下开声
    try {
      el.muted = true
      await el.play()
      needUnmuteHint.value = true
    } catch {
      /* 连静音都播不了则等下一次切换 */
    }
  }
}

async function enableSound() {
  if (preferMuted.value) return
  const el = videoRef.value
  if (!el) return
  el.muted = false
  el.volume = 1
  try {
    await el.play()
    soundUnlocked.value = true
    needUnmuteHint.value = false
  } catch {
    needUnmuteHint.value = true
  }
}

watch(
  () => [items.value.map((x) => x.resourceId).join('|'), props.config.fit] as const,
  () => {
    clearTimer()
    index.value = 0
    consecutiveImageErrors = 0
  },
  { immediate: true },
)

watch(
  current,
  (item) => {
    clearTimer()
    needUnmuteHint.value = false
    if (!item) return
    if (isVideoItem(item)) {
      void tryPlayVideo()
      return
    }
  },
  { immediate: true },
)

watch(preferMuted, (muted) => {
  if (!isVideo.value) return
  needUnmuteHint.value = false
  if (muted) {
    const el = videoRef.value
    if (el) el.muted = true
    return
  }
  void tryPlayVideo()
})

watch(
  () => props.config.intervalSec,
  () => {
    const cur = current.value
    if (!cur || isVideoItem(cur)) return
    scheduleImageNext()
  },
)

onBeforeUnmount(() => clearTimer())
</script>

<template>
  <div class="edu-body">
    <div v-if="!current" class="edu-empty">暂无宣教素材，请在面板配置中上传</div>
    <template v-else>
      <video
        v-if="isVideo"
        :key="current.resourceId"
        ref="videoRef"
        class="edu-media"
        :style="{ objectFit }"
        :src="current.url"
        :muted="preferMuted"
        autoplay
        playsinline
        @ended="onVideoEnded"
        @error="onVideoError"
      />
      <img
        v-else
        :key="current.resourceId"
        class="edu-media"
        :style="{ objectFit }"
        :src="current.url"
        :alt="current.fileName"
        @load="onImageReady(current.resourceId)"
        @error="onImageError(current.resourceId)"
      />
      <button
        v-if="isVideo && needUnmuteHint && !preferMuted"
        type="button"
        class="unmute-btn"
        @click.stop="enableSound"
      >
        点击开启声音
      </button>
      <div v-if="items.length > 1" class="edu-dots">
        <span
          v-for="(it, i) in items"
          :key="it.resourceId"
          class="edu-dot"
          :class="{ active: i === index % items.length }"
        />
      </div>
    </template>
  </div>
</template>

<style scoped>
.edu-body {
  position: relative;
  flex: 1 1 auto;
  min-height: 0;
  width: 100%;
  height: 100%;
  background: #0b1220;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}

.edu-empty {
  color: rgba(255, 255, 255, 0.45);
  font-size: 13px;
  padding: 12px;
  text-align: center;
}

.edu-media {
  width: 100%;
  height: 100%;
  display: block;
  background: #000;
}

.unmute-btn {
  position: absolute;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%);
  z-index: 2;
  border: none;
  border-radius: 999px;
  padding: 10px 18px;
  font-size: 14px;
  font-weight: 600;
  color: #fff;
  background: rgba(0, 0, 0, 0.72);
  cursor: pointer;
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.35);
}

.unmute-btn:hover {
  background: rgba(0, 0, 0, 0.88);
}

.edu-dots {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 8px;
  display: flex;
  justify-content: center;
  gap: 6px;
  pointer-events: none;
}

.edu-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.35);
}

.edu-dot.active {
  background: rgba(255, 255, 255, 0.9);
}
</style>
