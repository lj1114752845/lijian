<script setup lang="ts">
/**
 * 脚本旁小按钮：点开 Popover，摘要可用上下文并指引查 database 文档。
 */
import { NButton, NIcon, NPopover, NScrollbar } from 'naive-ui'
import { HelpCircleOutline } from '@vicons/ionicons5'

withDefaults(
  defineProps<{
    title?: string
    /** 一两句总述 */
    summary?: string
    /** 摘要要点（不必穷举字段） */
    bullets?: string[]
    /** 文档指引，如 docs/实施与AI/database */
    docHint?: string
  }>(),
  {
    title: '可用上下文',
    summary: '',
    bullets: () => [],
    docHint: '',
  },
)
</script>

<template>
  <NPopover trigger="click" placement="bottom-start" :width="360" display-directive="show">
    <template #trigger>
      <NButton
        quaternary
        circle
        size="tiny"
        class="ctx-btn"
        :aria-label="title"
        :title="title"
        @click.stop
      >
        <template #icon>
          <NIcon size="14"><HelpCircleOutline /></NIcon>
        </template>
      </NButton>
    </template>
    <div class="ctx-panel">
      <div class="ctx-title">{{ title }}</div>
      <NScrollbar style="max-height: 280px">
        <p v-if="summary" class="ctx-summary">{{ summary }}</p>
        <ul v-if="bullets.length" class="ctx-list">
          <li v-for="(b, i) in bullets" :key="i">{{ b }}</li>
        </ul>
        <p v-if="docHint" class="ctx-doc">
          字段口径以
          <code>{{ docHint }}</code>
          为准（打开 index.html 查表说明）。
        </p>
      </NScrollbar>
    </div>
  </NPopover>
</template>

<style scoped>
.ctx-btn {
  margin-left: 2px;
  vertical-align: middle;
  color: var(--n-text-color-3);
}
.ctx-panel {
  padding: 2px 0;
}
.ctx-title {
  font-size: 13px;
  font-weight: 600;
  margin-bottom: 8px;
}
.ctx-summary {
  margin: 0 0 8px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--n-text-color-2);
}
.ctx-list {
  margin: 0 0 8px;
  padding-left: 1.15em;
  font-size: 12px;
  line-height: 1.55;
  color: var(--n-text-color-2);
}
.ctx-doc {
  margin: 0;
  font-size: 12px;
  line-height: 1.5;
  color: var(--n-text-color-3);
}
.ctx-doc code {
  font-size: 12px;
  word-break: break-all;
}
</style>
