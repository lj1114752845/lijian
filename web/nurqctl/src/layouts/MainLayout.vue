<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { NLayout, NLayoutHeader, NLayoutSider, NScrollbar, useNotification } from 'naive-ui'
import { fetchCurrentUser } from '../api/auth'
import AppHeader from '../components/AppHeader.vue'
import AppSidebar from '../components/AppSidebar.vue'
import { useQcRealtimeBridge } from '../composables/useQcRealtimeBridge'
import { injectSession } from '../composables/useSession'
import { injectViewport } from '../composables/useViewport'

const route = useRoute()
const { patchUser, session } = injectSession()
const { siderWidth, siderCollapsedWidth } = injectViewport()
const collapsed = ref(false)

const notification = useNotification()
const { uiNotice } = useQcRealtimeBridge(session)
watch(
  () => uiNotice.notice.value,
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

/** 详情/长文页用 NScrollbar；列表铺满页走内部 flex-height，勿套外层滚动 */
const scrollMain = computed(() => route.meta.scrollMain === true)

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
      <AppHeader :collapsed="collapsed" />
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
        <div class="main-scroll" :class="{ 'main-scroll--flow': scrollMain }">
          <NScrollbar v-if="scrollMain" class="main-scrollbar">
            <router-view v-slot="{ Component }">
              <component :is="Component" class="route-view route-view--flow" />
            </router-view>
          </NScrollbar>
          <router-view v-else v-slot="{ Component }">
            <component :is="Component" class="route-view" />
          </router-view>
        </div>
      </div>
    </NLayout>
  </NLayout>
</template>

<style scoped>
.app-shell {
  inset: 0;
  overflow: hidden;
}

/* Naive Layout 内层滚动容器默认不撑满；与 nursing 同口径强制铺满 */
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

/* 侧栏 + 主栏横向铺满剩余宽度 */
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
  min-width: 0;
  height: 0;
  overflow: hidden;
  padding: var(--content-pad);
  display: flex;
  flex-direction: column;
}

.main-scroll--flow {
  padding-right: 4px;
}

.main-scrollbar {
  flex: 1;
  min-height: 0;
  height: 100%;
}

.main-scrollbar :deep(.n-scrollbar-container) {
  max-height: 100%;
}

.main-scrollbar :deep(.n-scrollbar-content) {
  min-height: 100%;
  box-sizing: border-box;
}
</style>
