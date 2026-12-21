<script setup lang="ts">
import { Editor } from '@wangeditor/editor-for-vue'
import {
  i18nChangeLanguage,
  type IDomEditor,
  type IEditorConfig,
} from '@wangeditor/editor'
import '@wangeditor/editor/dist/css/style.css'
import { computed, onBeforeUnmount, shallowRef, watch } from 'vue'
import { sanitizeRichHtml } from '../../utils/sanitizeHtml'
import type { RichTextPanelConfig } from './types'

i18nChangeLanguage('zh-CN')

const props = withDefaults(
  defineProps<{
    config: RichTextPanelConfig
    /** 展示模式可编辑；配置模式仅预览 */
    interactive?: boolean
  }>(),
  { interactive: true },
)

const emit = defineEmits<{
  'update:html': [html: string]
}>()

const editorRef = shallowRef<IDomEditor | null>(null)
const html = shallowRef(props.config.html || '')

watch(
  () => props.config.html,
  (v) => {
    if (v !== html.value) html.value = v || ''
  },
)

/** 无顶栏；选中文本后用 hoverbar 设样式 */
const editorConfig = computed<Partial<IEditorConfig>>(() => ({
  placeholder: '点击编辑备忘，选中文字可设置样式…',
  scroll: true,
  autoFocus: false,
  readOnly: !props.interactive,
  hoverbarKeys: {
    text: {
      menuKeys: [
        'headerSelect',
        'fontSize',
        '|',
        'bold',
        'italic',
        'underline',
        'through',
        'color',
        'bgColor',
        'clearStyle',
        '|',
        'bulletedList',
        'numberedList',
      ],
    },
    // 不提供链接/图片/表格等悬浮菜单
    link: { menuKeys: [] },
    image: { menuKeys: [] },
    table: { menuKeys: [] },
    divider: { menuKeys: [] },
    video: { menuKeys: [] },
    pre: { menuKeys: [] },
  },
}))

function onCreated(editor: IDomEditor) {
  editorRef.value = editor
}

function onChange(editor: IDomEditor) {
  if (!props.interactive) return
  const next = sanitizeRichHtml(editor.getHtml())
  html.value = next
  emit('update:html', next)
}

/** 展示态消毒，避免布局里残留 script/on* 在值班室浏览器执行 */
const safePreviewHtml = computed(() => sanitizeRichHtml(props.config.html || ''))

onBeforeUnmount(() => {
  const editor = editorRef.value
  if (editor == null) return
  editor.destroy()
  editorRef.value = null
})
</script>

<template>
  <div v-if="!interactive" class="rich-text-panel rich-text-panel--preview">
    <div class="rich-text-panel__html" v-html="safePreviewHtml" />
  </div>
  <div v-else class="rich-text-panel">
    <Editor
      class="rich-text-panel__editor"
      style="height: 100%; overflow-y: hidden"
      v-model="html"
      :default-config="editorConfig"
      mode="default"
      @on-created="onCreated"
      @on-change="onChange"
    />
  </div>
</template>

<style scoped>
.rich-text-panel {
  display: flex;
  flex-direction: column;
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
  background: var(--panel-body-bg);
  user-select: text;
  touch-action: auto;
}

.rich-text-panel--preview {
  user-select: none;
  overflow: auto;
}

.rich-text-panel__html {
  padding: 10px 12px;
  font-size: 14px;
  line-height: 1.6;
  color: var(--text-h);
}

.rich-text-panel__html :deep(p) {
  margin: 0 0 0.4em;
}

.rich-text-panel__editor {
  flex: 1 1 auto;
  min-height: 0;
  overflow: hidden;
}

.rich-text-panel :deep(.w-e-text-container) {
  background: transparent !important;
}

.rich-text-panel :deep(.w-e-scroll) {
  min-height: 0 !important;
  height: 100% !important;
}

.rich-text-panel :deep(.w-e-text-container [data-slate-editor]) {
  padding: 10px 12px;
  min-height: 120px;
}
</style>
