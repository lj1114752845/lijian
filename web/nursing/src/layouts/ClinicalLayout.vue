<script setup lang="ts">
import { computed, onMounted, onUnmounted, provide, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { NLayout, NLayoutHeader, NLayoutSider, useMessage, useNotification } from 'naive-ui'
import { fetchCurrentUser } from '../api/auth'
import type { UserScopeOption } from '../api/types'
import { listBedPatients } from '../api/bed'
import { onRealtimeEvent } from '../api/realtime'
import { realtimeEventMatchesWard } from '../composables/useRealtimeReload'
import AppHeader from '../components/AppHeader.vue'
import ClinicalSidebar from '../components/ClinicalSidebar.vue'
import CriticalAlertModal from '../components/CriticalAlertModal.vue'
import NoticeAckModal from '../components/NoticeAckModal.vue'
import { injectSession } from '../composables/useSession'
import { injectViewport } from '../composables/useViewport'
import { useWorkingWard } from '../composables/useWorkingWard'
import { useRealtimeBridge } from '../composables/useRealtimeBridge'
import type { BedPatient } from '../types/bed'

const route = useRoute()
const message = useMessage()
const notification = useNotification()
const viewport = injectViewport()
const { patchUser, session } = injectSession()
const { wardCode, wardMatchKeys } = useWorkingWard()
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

const collapsed = ref(false)
const patients = ref<BedPatient[]>([])
const loadingPatients = ref(false)
const viewEpoch = ref(0)

const siderWidth = viewport.siderWidth
const siderCollapsedWidth = viewport.siderCollapsedWidth
const viewKey = computed(() => `${String(route.name ?? route.path)}:${viewEpoch.value}`)

const cureNo = computed(() => String(route.query.cureNo ?? '').trim())
const currentPatient = computed(
  () => patients.value.find((p) => p.cureNo === cureNo.value) ?? null,
)

provide('clinicalPatient', currentPatient)
provide('clinicalPatients', patients)
provide('clinicalPatientsLoading', loadingPatients)

async function loadPatients() {
  const cure = cureNo.value
  if (!cure) {
    patients.value = []
    return
  }
  loadingPatients.value = true
  try {
    // 仅凭 cureNo：后端定位病区后返回同病区在床列表
    patients.value = await listBedPatients(null, cure)
  } catch (e) {
    patients.value = []
    message.error(e instanceof Error ? e.message : '加载病人失败')
  } finally {
    loadingPatients.value = false
  }
}

function refresh() {
  viewEpoch.value += 1
  void loadPatients()
  message.success('已重新加载当前页')
}

function onScopeChanged(_scope: UserScopeOption) {
  refresh()
}

onMounted(() => {
  void fetchCurrentUser()
    .then((user) => patchUser(user))
    .catch(() => {})
  void loadPatients()
})

watch(cureNo, () => {
  void loadPatients()
})

/** 浏览器标签：护理系统-模块（病人名） */
watch(
  [() => route.meta.title, currentPatient],
  () => {
    const page = typeof route.meta.title === 'string' ? route.meta.title.trim() : ''
    const name = (currentPatient.value?.name ?? '').trim()
    if (page && name) {
      document.title = `护理系统-${page}（${name}）`
    } else if (page) {
      document.title = `护理系统-${page}`
    } else if (name) {
      document.title = `护理系统（${name}）`
    } else {
      document.title = '护理系统'
    }
  },
  { immediate: true },
)

const stopRealtime = onRealtimeEvent((e) => {
  if (e.type !== 'PATIENT_CHANGED') return
  if (!cureNo.value) return
  if (!realtimeEventMatchesWard(e.wardCode, wardMatchKeys.value)) return
  // 病人 tab：只跟当前就诊号，避免同病区其它人变更刷侧栏
  const evCure = (e.cureNo ?? '').trim()
  if (evCure && evCure.toUpperCase() !== cureNo.value.toUpperCase()) return
  void loadPatients()
})
onUnmounted(() => stopRealtime())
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
        <ClinicalSidebar :collapsed="collapsed" @toggle="collapsed = !collapsed" />
      </NLayoutSider>
      <div class="main-pane">
        <div class="main-scroll">
          <router-view v-slot="{ Component }">
            <component :is="Component" :key="viewKey" class="route-view" />
          </router-view>
        </div>
      </div>
    </NLayout>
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

.route-view {
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
}
</style>
