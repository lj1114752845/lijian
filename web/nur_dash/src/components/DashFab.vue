<script setup lang="ts">
import { CloseOutline, SettingsOutline } from '@vicons/ionicons5'
import {
  NButton,
  NDropdown,
  NIcon,
  NInput,
  useDialog,
  useMessage,
  type DropdownOption,
} from 'naive-ui'
import { computed, h, ref } from 'vue'
import { useDashStore } from '../composables/useDashStore'
import { ensurePanelCatalog } from '../panels/catalog'
import { listPanelDefs } from '../panels/definition'

ensurePanelCatalog()
import FooterSettings from './FooterSettings.vue'
import GlobalSettings from './GlobalSettings.vue'
import HeaderSettings from './HeaderSettings.vue'
import SaveLayoutDialog from './SaveLayoutDialog.vue'

const store = useDashStore()
const message = useMessage()
const dialog = useDialog()
const open = ref(false)
const settingsOpen = ref(false)
const headerSettingsOpen = ref(false)
const footerSettingsOpen = ref(false)
const saveLayoutOpen = ref(false)

const props = defineProps<{
  currentWardCode?: string
}>()

const options = computed<DropdownOption[]>(() => {
  if (store.mode.value === 'view') {
    return [
      { label: '顶栏配置', key: 'header-settings' },
      { label: '底栏配置', key: 'footer-settings' },
      { label: '返回配置', key: 'enter-edit' },
    ]
  }
  const pages: DropdownOption[] = store.app.value.pages.map((p) => ({
    label: p.id === store.app.value.common.activePageId ? `✓ ${p.name}` : p.name,
    key: `page:${p.id}`,
  }))
  return [
    {
      label: '添加面板',
      key: 'add',
      children: listPanelDefs().map((d) => ({
        label: d.label,
        key: `add-${d.type}`,
      })),
    },
    { label: '新建页面', key: 'add-page' },
    { label: '重命名当前页', key: 'rename-page' },
    { label: '删除当前页', key: 'remove-page' },
    { label: '清空当前页', key: 'clear-page' },
    { type: 'divider', key: 'd1' },
    { label: '切换页面', key: 'pages', children: pages },
    { type: 'divider', key: 'd2' },
    { label: '全局配置', key: 'global-settings' },
    { label: '顶栏配置', key: 'header-settings' },
    { label: '底栏配置', key: 'footer-settings' },
    { label: '保存布局', key: 'save-layout' },
    { label: '进入展示', key: 'enter-view' },
  ]
})

function onSelect(key: string | number) {
  const k = String(key)
  open.value = false
  if (k.startsWith('add-')) {
    const type = k.slice(4)
    if (!store.addPanel(type)) message.warning('当前页已无空位可放新面板')
    return
  }
  if (k === 'add-page') {
    store.addPage()
    message.success('已新建页面')
    return
  }
  if (k === 'rename-page') {
    const page = store.activePage.value
    if (!page) return
    const draft = ref(page.name)
    dialog.create({
      title: '重命名页面',
      content: () =>
        h(NInput, {
          value: draft.value,
          maxlength: 32,
          autofocus: true,
          'onUpdate:value': (v: string) => {
            draft.value = v
          },
        }),
      positiveText: '确定',
      negativeText: '取消',
      onPositiveClick: () => {
        const name = draft.value.trim()
        if (!name) {
          message.warning('名称不能为空')
          return false
        }
        store.renamePage(page.id, name)
      },
    })
    return
  }
  if (k === 'remove-page') {
    const page = store.activePage.value
    if (!page) return
    if (store.app.value.pages.length <= 1) {
      message.warning('至少保留一页')
      return
    }
    dialog.warning({
      title: '删除页面',
      content: `删除页面「${page.name}」及其全部面板？`,
      positiveText: '删除',
      negativeText: '取消',
      onPositiveClick: () => store.removePage(page.id),
    })
    return
  }
  if (k === 'clear-page') {
    dialog.warning({
      title: '清空当前页',
      content: '清空当前页全部面板？',
      positiveText: '清空',
      negativeText: '取消',
      onPositiveClick: () => store.clearCurrentPage(),
    })
    return
  }
  if (k === 'global-settings') {
    settingsOpen.value = true
    return
  }
  if (k === 'header-settings') {
    headerSettingsOpen.value = true
    return
  }
  if (k === 'footer-settings') {
    footerSettingsOpen.value = true
    return
  }
  if (k === 'save-layout') {
    saveLayoutOpen.value = true
    return
  }
  if (k === 'enter-view') {
    store.setMode('view')
    return
  }
  if (k === 'enter-edit') {
    store.setMode('edit')
    return
  }
  if (k.startsWith('page:')) {
    store.switchPage(k.slice(5))
  }
}
</script>

<template>
  <div class="fab">
    <NDropdown
      trigger="manual"
      placement="top-end"
      :show="open"
      :options="options"
      @select="onSelect"
      @clickoutside="open = false"
    >
      <NButton
        type="primary"
        circle
        size="small"
        class="fab__btn"
        :title="open ? '收起' : '操作'"
        @click="open = !open"
      >
        <template #icon>
          <NIcon size="16">
            <CloseOutline v-if="open" />
            <SettingsOutline v-else />
          </NIcon>
        </template>
      </NButton>
    </NDropdown>
    <GlobalSettings v-model:show="settingsOpen" />
    <HeaderSettings v-model:show="headerSettingsOpen" />
    <FooterSettings v-model:show="footerSettingsOpen" />
    <SaveLayoutDialog v-model:show="saveLayoutOpen" :current-ward-code="props.currentWardCode" />
  </div>
</template>

<style scoped>
.fab {
  position: absolute;
  right: 16px;
  bottom: 16px;
  z-index: 30;
}

.fab__btn {
  width: 36px;
  height: 36px;
  box-shadow: var(--shadow);
}
</style>
