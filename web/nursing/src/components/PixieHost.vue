<script setup lang="ts">
/**
 * 护理主壳挂件：
 * - 默认左下角；大小默认档 6
 * - 点击角色：characterClick → false → 库内置安慰语（无通知音）
 * - 系统实时通知：仅气泡文案（通知音由护理端 noticeSound 播放）
 * - 隐藏后可由顶栏「启用精灵」恢复
 */
import { onBeforeUnmount, onMounted, shallowRef, watch } from 'vue'
import { mountWhale, type WhaleHandle, type WhaleSettings } from '@lijian/pixie'
import '@lijian/pixie/style.css'
import { patchPixiePrefs, pixiePrefs } from '../composables/pixiePrefs'
import { setPixieNoticeHandler } from '../composables/pixieNotice'
import { warmNoticeSound } from '../utils/noticeSound'

const hostEl = shallowRef<HTMLElement | null>(null)
const pixie = shallowRef<WhaleHandle | null>(null)

function showNotice(text: string) {
  const handle = pixie.value
  if (!handle || pixiePrefs.value.hidden) return
  handle.setPages([
    {
      id: 'notice',
      label: '消息',
      body: text,
    },
  ])
  handle.openBubble({ pageIndex: 0 })
}

function persistFromWidget(patch: Partial<WhaleSettings>) {
  patchPixiePrefs({
    scaleLevel: patch.scaleLevel ?? pixiePrefs.value.scaleLevel,
    volumeLevel: patch.volumeLevel ?? pixiePrefs.value.volumeLevel,
    bubbleOn: patch.bubbleOn ?? pixiePrefs.value.bubbleOn,
    hidden: patch.hidden ?? pixiePrefs.value.hidden,
  })
}

onMounted(() => {
  const el = hostEl.value
  if (!el) return
  warmNoticeSound()
  const saved = pixiePrefs.value
  pixie.value = mountWhale(el, {
    pages: [],
    bubbleDurationMs: 3000,
    scaleLevel: saved.scaleLevel,
    volumeLevel: saved.volumeLevel,
    bubbleOn: saved.bubbleOn,
    hidden: saved.hidden,
    hideMenuBtn: false,
    h: 'left',
    v: 'bottom',
    on: {
      characterClick: () => false,
      bubbleClick: () => undefined,
      settingsChange: (patch) => persistFromWidget(patch),
    },
  })
  setPixieNoticeHandler(showNotice)
})

watch(
  () => pixiePrefs.value.hidden,
  (hidden) => {
    pixie.value?.setSettings({ hidden })
  },
)

onBeforeUnmount(() => {
  setPixieNoticeHandler(null)
  pixie.value?.destroy()
  pixie.value = null
})
</script>

<template>
  <div ref="hostEl" class="pixie-host" aria-hidden="true" />
</template>

<style scoped>
.pixie-host {
  position: contents;
}
</style>
