<script setup lang="ts">
import { ChevronUpOutline } from '@vicons/ionicons5'
import { computed, ref } from 'vue'
import { NIcon, NPopover } from 'naive-ui'
import { useDashStore } from '../composables/useDashStore'

const store = useDashStore()

const footer = computed(() => store.app.value.common.footer)
const pages = computed(() => store.app.value.pages)
const activeId = computed(() => store.app.value.common.activePageId)
const pagePopShow = ref(false)

const showBar = computed(
  () =>
    footer.value.visible &&
    (footer.value.showMarquee || (footer.value.showPageSwitch && pages.value.length > 0)),
)

const activePageName = computed(() => {
  const hit = pages.value.find((p) => p.id === activeId.value)
  return hit?.name ?? '页面'
})

const marqueeStyle = computed(() => ({
  fontSize: `${footer.value.marqueeFontSize}px`,
  color: footer.value.marqueeColor || undefined,
  ['--marquee-duration' as string]: `${footer.value.marqueeSpeedSec}s`,
}))

const marqueeText = computed(() => footer.value.marqueeText.trim() || ' ')

function onSwitch(pageId: string) {
  store.switchPage(pageId)
  pagePopShow.value = false
}
</script>

<template>
  <footer v-if="showBar" class="dash-foot">
    <div v-if="footer.showMarquee" class="marquee" :style="marqueeStyle">
      <div class="marquee__track">
        <span class="marquee__item">{{ marqueeText }}</span>
        <span class="marquee__item" aria-hidden="true">{{ marqueeText }}</span>
      </div>
    </div>
    <div v-else class="marquee marquee--empty" />

    <div v-if="footer.showPageSwitch && pages.length" class="pages">
      <NPopover
        v-model:show="pagePopShow"
        trigger="click"
        placement="top-end"
        :show-arrow="false"
      >
        <template #trigger>
          <button type="button" class="pages__trigger" title="切换页面">
            <span class="pages__label">{{ activePageName }}</span>
            <NIcon size="14" class="pages__chevron">
              <ChevronUpOutline />
            </NIcon>
          </button>
        </template>
        <div class="pages-menu" role="listbox" aria-label="页面列表">
          <button
            v-for="p in pages"
            :key="p.id"
            type="button"
            class="pages-menu__item"
            :class="{ active: p.id === activeId }"
            role="option"
            :aria-selected="p.id === activeId"
            @click="onSwitch(p.id)"
          >
            {{ p.name }}
          </button>
        </div>
      </NPopover>
    </div>
  </footer>
</template>

<style scoped>
.dash-foot {
  flex: 0 0 auto;
  display: flex;
  align-items: stretch;
  width: 100%;
  box-sizing: border-box;
  min-height: 40px;
  padding: 0;
  margin: 0;
  background: var(--chrome-bg);
  border-top: 1px solid var(--panel-border);
  color: var(--text-h);
}

/* 占满「页面按钮」以外的全部宽度 */
.marquee {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  display: flex;
  align-items: center;
  container-type: inline-size;
  container-name: dash-marquee;
}

.marquee--empty {
  min-height: 40px;
}

.marquee__track {
  display: flex;
  width: max-content;
  will-change: transform;
  animation: marquee-scroll var(--marquee-duration, 28s) linear infinite;
}

/* 每段至少铺满跑马区域宽度，避免两侧大块空白 */
.marquee__item {
  flex: 0 0 auto;
  box-sizing: border-box;
  min-width: 100cqw;
  padding-right: 3em;
  white-space: nowrap;
  color: inherit;
}

.pages {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  padding: 6px 12px;
}

.pages__trigger {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  max-width: 160px;
  border: 1px solid var(--panel-border);
  background: var(--panel-body-bg);
  color: var(--text-h);
  font-size: 13px;
  line-height: 1.2;
  padding: 5px 10px;
  border-radius: 999px;
  cursor: pointer;
}

.pages__trigger:hover {
  border-color: var(--accent);
}

.pages__label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pages__chevron {
  flex-shrink: 0;
  opacity: 0.7;
}

.pages-menu {
  min-width: 140px;
  max-width: 260px;
  max-height: 280px;
  overflow: auto;
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 4px 0;
}

.pages-menu__item {
  display: block;
  width: 100%;
  text-align: left;
  border: none;
  background: transparent;
  padding: 8px 12px;
  font-size: 13px;
  color: var(--text-h);
  cursor: pointer;
  border-radius: 4px;
}

.pages-menu__item:hover {
  background: rgba(var(--color-primary-rgb), 0.08);
}

.pages-menu__item.active {
  color: var(--accent);
  font-weight: 600;
  background: rgba(var(--color-primary-rgb), 0.1);
}

@keyframes marquee-scroll {
  from {
    transform: translateX(0);
  }
  to {
    transform: translateX(-50%);
  }
}

@media (prefers-reduced-motion: reduce) {
  .marquee__track {
    animation: none;
  }
}
</style>
