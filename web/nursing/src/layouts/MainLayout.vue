<script setup lang="ts">
import { computed, onMounted, provide, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { NLayout, NLayoutHeader, NLayoutSider, NScrollbar, useMessage, useNotification } from 'naive-ui'
import { fetchCurrentUser } from '../api/auth'
import type { UserScopeOption } from '../api/types'
import AppHeader from '../components/AppHeader.vue'
import AppSidebar from '../components/AppSidebar.vue'
import PixieHost from '../components/PixieHost.vue'
import CriticalAlertModal from '../components/CriticalAlertModal.vue'
import NoticeAckModal from '../components/NoticeAckModal.vue'
import WardTabs from '../components/WardTabs.vue'
import { boardFiltersKey, defaultDischargedRange } from '../composables/useBoardFilters'
import { injectSession } from '../composables/useSession'
import { injectViewport } from '../composables/useViewport'
import { useWorkingWard } from '../composables/useWorkingWard'
import { useRealtimeBridge } from '../composables/useRealtimeBridge'
import type { WardTab } from '../types/bed'

const route = useRoute()
const message = useMessage()
const notification = useNotification()
const viewport = injectViewport()
const { patchUser, session } = injectSession()
const { wardCode, feedback: wardFeedback } = useWorkingWard()
watch(wardFeedback, (item) => {
  if (item) message[item.type](item.message)
}, { flush: 'sync' })
const { uiNotice: realtimeNotice } = useRealtimeBridge(wardCode, session)
watch(
  () => realtimeNotice.notice.value,
  (n) => {
    if (n) {
      notification[n.type]({
        title: n.text,
        duration: 2000,
        keepAliveOnHover: false,
        closable: false,
      })
    }
  },
)
const isBedBoard = computed(() => route.name === 'beds')

const collapsed = ref(false)
const stayStatus = ref('in')
const dischargedRange = ref<[number, number] | null>(defaultDischargedRange())
const keyword = ref('')
const viewMode = ref<'grid' | 'list'>('grid')
const footerTab = ref('all')
const tabCounts = ref<Record<string, number>>({})
const refreshKey = ref(0)
/** 强制重挂载当前模块页（顶栏「刷新」） */
const viewEpoch = ref(0)

const footerTabs = computed<WardTab[]>(() => {
  const counts = tabCounts.value
  return [
    { id: 'all', code: '全部', name: '全部病人', count: counts.all ?? 0 },
    { id: 'mine', code: '管辖', name: '我的管辖', count: counts.mine ?? 0 },
  ]
})

const siderWidth = viewport.siderWidth
const siderCollapsedWidth = viewport.siderCollapsedWidth
const viewKey = computed(() => `${String(route.name ?? route.path)}:${viewEpoch.value}`)

provide(boardFiltersKey, {
  stayStatus,
  dischargedRange,
  keyword,
  viewMode,
  footerTab,
  tabCounts,
  refreshKey,
})

function refresh() {
  viewEpoch.value += 1
  refreshKey.value += 1
  message.success('已重新加载当前页')
}

function changeFooterTab(id: string) {
  footerTab.value = id
}

function onScopeChanged(_scope: UserScopeOption) {
  refresh()
}

onMounted(() => {
  void fetchCurrentUser()
    .then((user) => patchUser(user))
    .catch(() => {
      // 会话过期由 http 层处理
    })
})
</script>

<template>
  <NLayout class="app-shell" position="absolute" :native-scrollbar="false">
    <NLayoutHeader bordered class="header">
      <AppHeader :collapsed="collapsed" @refresh="refresh" @scope-changed="onScopeChanged" />
    </NLayoutHeader>
    <NLayout has-sider class="body" :native-scrollbar="false">
      <NLayoutSider
        collapse-mode="width"
        :collapsed="collapsed"
        :collapsed-width="siderCollapsedWidth"
        :width="siderWidth"
        :native-scrollbar="false"
        :bordered="false"
        content-style="display:flex;flex-direction:column;height:100%"
      >
        <AppSidebar :collapsed="collapsed" @toggle="collapsed = !collapsed" />
      </NLayoutSider>
      <div class="main-pane">
        <div class="main-scroll" :class="{ 'main-scroll--flow': isBedBoard }">
          <NScrollbar v-if="isBedBoard" class="board-scrollbar">
            <router-view v-slot="{ Component }">
              <component :is="Component" :key="viewKey" class="route-view" />
            </router-view>
          </NScrollbar>
          <router-view v-else v-slot="{ Component }">
            <component :is="Component" :key="viewKey" class="route-view" />
          </router-view>
        </div>
        <footer v-if="isBedBoard" class="ward-footer">
          <WardTabs :tabs="footerTabs" :active-id="footerTab" @change="changeFooterTab" />
        </footer>
      </div>
    </NLayout>
    <!-- 护理主壳挂载；消息只作气泡提示，不改动原通知 -->
    <PixieHost />
    <!-- 危急值强制弹窗：责护/无责护全员；确认前不关闭；跨端SSE同步消失 -->
    <CriticalAlertModal :ward-code="wardCode" :my-emp-no="session?.user?.empNo ?? ''" />
    <NoticeAckModal :ward-code="wardCode" />
  </NLayout>
</template>

<style scoped>
.app-shell {
  inset: 0;
  overflow: hidden;
}

/* 关掉外层 Layout 自带滚动，勿波及床位板 NScrollbar */
.app-shell :deep(> .n-scrollbar),
.app-shell :deep(> .n-layout-scroll-container),
.body :deep(> .n-scrollbar),
.body :deep(> .n-layout-scroll-container) {
  overflow: hidden !important;
  height: 100% !important;
  max-height: 100%;
}

.app-shell :deep(> .n-scrollbar),
.app-shell :deep(> .n-layout-scroll-container),
.app-shell :deep(> .n-scrollbar > .n-scrollbar-container),
.app-shell :deep(> .n-scrollbar > .n-scrollbar-container > .n-scrollbar-content) {
  display: flex;
  flex-direction: column;
  height: 100% !important;
  max-height: 100%;
  min-height: 0;
  overflow: hidden !important;
}

.app-shell :deep(> .n-scrollbar > .n-scrollbar-container > .n-scrollbar-content) {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.app-shell :deep(> .n-scrollbar > .n-scrollbar-rail),
.body :deep(> .n-scrollbar > .n-scrollbar-rail) {
  display: none !important;
}

.header {
  flex-shrink: 0;
  height: var(--header-h);
  padding: 0;
}

.body {
  flex: 1 1 auto;
  min-height: 0;
  height: auto !important;
  overflow: hidden;
}

.body :deep(> .n-scrollbar),
.body :deep(> .n-layout-scroll-container),
.body :deep(> .n-scrollbar > .n-scrollbar-container),
.body :deep(> .n-scrollbar > .n-scrollbar-container > .n-scrollbar-content) {
  display: flex !important;
  flex-direction: row;
  flex-wrap: nowrap;
  width: 100%;
  height: 100% !important;
  max-height: 100%;
  min-height: 0;
  overflow: hidden !important;
}

.body :deep(.n-layout-sider) {
  background: linear-gradient(180deg, var(--sider-from) 0%, var(--sider-to) 100%);
}

.main-pane {
  flex: 1;
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background:
    radial-gradient(1200px 400px at 0% 0%, var(--color-page-glow), transparent 50%),
    var(--color-page);
}

.main-scroll {
  flex: 1;
  min-height: 0;
  height: 0;
  overflow: hidden;
  padding: var(--content-pad);
  display: flex;
  flex-direction: column;
}

/* 床位板：Naive 滚动条（与侧栏等模块一致），不用浏览器原生条 */
.main-scroll--flow {
  overflow: hidden;
  padding-right: 4px;
}

.board-scrollbar {
  flex: 1;
  min-height: 0;
  height: 100%;
}

.board-scrollbar :deep(.n-scrollbar-container) {
  max-height: 100%;
}

.board-scrollbar :deep(.n-scrollbar-content) {
  min-height: 100%;
}

.ward-footer {
  flex-shrink: 0;
  box-sizing: border-box;
  height: var(--footer-h);
  display: flex;
  align-items: stretch;
  background: var(--color-footer);
  border-top: 1px solid var(--color-border);
  box-shadow: 0 -8px 24px var(--card-shadow);
  padding: 0 12px;
}
</style>
