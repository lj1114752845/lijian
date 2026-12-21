<script setup lang="ts">
import { ChevronDownOutline } from '@vicons/ionicons5'
import { computed, onMounted, onUnmounted, provide, ref, watch } from 'vue'
import {
  DATA_PANEL_EDITING_KEY,
  DATA_PANEL_HOST_KEY,
} from '@lijian/data-panel'
import '@lijian/data-panel/style.css'
import { dashDataPanelHost } from '../dataPanel/host'
import { useRouter } from 'vue-router'
import { NButton, NIcon, NPopover, NSpin, useMessage } from 'naive-ui'
import { fetchDashLayout } from '../api/dashLayout'
import { ApiError } from '../api/http'
import { updateDefaultDept } from '../api/auth'
import type { UserScopeOption } from '../api/types'
import { useDashStore } from '../composables/useDashStore'
import { useDashVars } from '../composables/useDashVars'
import { usePublicBranding } from '../composables/usePublicBranding'
import { injectSession } from '../composables/useSession'
import { skinOf } from '../skins'
import DashCanvas from './DashCanvas.vue'
import DashFab from './DashFab.vue'
import DashFooter from './DashFooter.vue'
import DashSkinSwitcher from './DashSkinSwitcher.vue'
import PanelInspector from './PanelInspector.vue'
import ScreenNoticeAck from './ScreenNoticeAck.vue'

const store = useDashStore()
const router = useRouter()
const message = useMessage()
const { session, signOut, patchUser } = injectSession()
const { displayName: hospitalName, ensureLoaded } = usePublicBranding()
const PRODUCT_TAB_TITLE = '护理大屏'
const { setVar } = useDashVars()

provide(DATA_PANEL_HOST_KEY, dashDataPanelHost)
provide(
  DATA_PANEL_EDITING_KEY,
  computed(() => store.mode.value === 'edit'),
)

const skin = computed(() => skinOf(store.app.value.common.theme))
const header = computed(() => store.app.value.common.header)
const nowText = ref('')
const nowIso = ref('')
const switchingWard = ref(false)
const wardPopShow = ref(false)
let clockTimer: ReturnType<typeof setInterval> | null = null

const scopeList = computed(() => session.value?.user.scopes ?? [])

const wardList = computed(() => {
  const scopes = scopeList.value
  const wards = scopes.filter((s) => s.type.toUpperCase() === 'WARD')
  return wards.length ? wards : scopes
})

const currentWard = computed<UserScopeOption | null>(() => {
  const list = wardList.value
  if (!list.length) return null
  const id = session.value?.user.defaultDeptId
  if (id != null) {
    const hit = list.find((s) => s.id === id)
    if (hit) return hit
  }
  return list[0] ?? null
})

const wardLabel = computed(
  () => currentWard.value?.name || session.value?.user.defaultDeptName || '未绑定病区',
)

/**
 * 展示模式：布局请求结束前不挂载画布，避免本机草稿先打一轮 call、apply 后再打一轮。
 * 配置模式不挡画布。
 */
const layoutReady = ref(store.mode.value !== 'view')
let layoutLoadSeq = 0
/** 展示下已处理完的病区 code（含无发布配置）；同 code 不重复请求 */
let layoutReadyWard: string | null = null
/** 请求中的病区 code，挡住并发重复 */
let layoutInflightWard: string | null = null

function resetLayoutLoadState() {
  layoutReadyWard = null
  layoutInflightWard = null
}

async function loadPublishedLayout() {
  if (store.mode.value !== 'view') {
    layoutReady.value = true
    resetLayoutLoadState()
    return
  }

  const ward = currentWard.value?.code?.trim() || ''
  if (!ward) {
    // 已登录且没有可选病区：放开画布，避免永久转圈
    if (session.value?.user && wardList.value.length === 0) {
      layoutReady.value = true
    }
    return
  }
  if (ward === layoutReadyWard || ward === layoutInflightWard) return

  layoutInflightWard = ward
  layoutReady.value = false
  const seq = ++layoutLoadSeq
  try {
    const dto = await fetchDashLayout(ward)
    if (seq !== layoutLoadSeq || store.mode.value !== 'view') return
    if (dto?.layoutJson && !store.applyPublishedApp(dto.layoutJson)) {
      message.warning('已发布布局无法解析，仍用当前配置')
    }
    layoutReadyWard = ward
  } catch (e) {
    if (seq !== layoutLoadSeq) return
    message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '加载布局失败')
  } finally {
    if (seq === layoutLoadSeq) {
      layoutInflightWard = null
      layoutReady.value = true
    }
  }
}

watch(
  () => [store.mode.value, currentWard.value?.code?.trim() || ''] as const,
  ([mode, code], prev) => {
    setVar('WardCode', code)
    if (mode !== 'view') {
      layoutReady.value = true
      resetLayoutLoadState()
      return
    }
    // 进入展示或病区变化：清掉「已就绪」，允许重新请求
    if (!prev || prev[0] !== 'view' || prev[1] !== code) {
      layoutReadyWard = null
    }
    void loadPublishedLayout()
  },
  { immediate: true },
)

function textStyle(part: { fontSize: number; color: string }) {
  return {
    fontSize: `${part.fontSize}px`,
    color: part.color || undefined,
  }
}

const hospitalStyle = computed(() => textStyle(header.value.hospital))
const clockStyle = computed(() => textStyle(header.value.clock))
const wardStyle = computed(() => textStyle(header.value.ward))

const showHeaderBar = computed(() => {
  const h = header.value
  return (
    h.visible &&
    (h.showHospital || h.showClock || h.showWard || h.showLogout)
  )
})

function pad2(n: number) {
  return String(n).padStart(2, '0')
}

function tickClock() {
  const d = new Date()
  const week = ['日', '一', '二', '三', '四', '五', '六'][d.getDay()]
  nowIso.value = d.toISOString()
  nowText.value = `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())} 周${week} ${pad2(d.getHours())}:${pad2(d.getMinutes())}:${pad2(d.getSeconds())}`
}

onMounted(() => {
  document.title = PRODUCT_TAB_TITLE
  void ensureLoaded()
  tickClock()
  clockTimer = setInterval(tickClock, 1000)
})

onUnmounted(() => {
  if (clockTimer) clearInterval(clockTimer)
})

async function onPickWard(scope: UserScopeOption) {
  if (scope.id === currentWard.value?.id) {
    wardPopShow.value = false
    return
  }
  switchingWard.value = true
  try {
    const user = await updateDefaultDept(scope.id)
    patchUser(user)
    wardPopShow.value = false
    const kind = scope.type.toUpperCase() === 'WARD' ? '病区' : '科室'
    message.success(`已切换至${kind}：${scope.name}`)
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '切换失败')
  } finally {
    switchingWard.value = false
  }
}

async function onLogout() {
  await signOut()
  message.success('已退出')
  await router.replace({ name: 'login', query: { reason: 'logout' } })
}
</script>

<template>
  <div class="dash-shell" :class="[store.mode.value, `skin-${skin.id}`]">
    <header v-if="showHeaderBar" class="dash-top">
      <div class="dash-top__main">
        <h1 v-if="header.showHospital" class="hospital" :style="hospitalStyle">{{ hospitalName }}</h1>
        <time
          v-if="header.showClock"
          class="clock"
          :datetime="nowIso"
          :style="clockStyle"
        >{{ nowText }}</time>
        <NPopover
          v-if="header.showWard"
          v-model:show="wardPopShow"
          trigger="click"
          placement="bottom-start"
          :disabled="!wardList.length || switchingWard"
        >
          <template #trigger>
            <button
              type="button"
              class="ward"
              :class="{ disabled: !wardList.length || switchingWard }"
              :disabled="!wardList.length || switchingWard"
              :style="wardStyle"
            >
              <span>{{ wardLabel }}</span>
              <NIcon v-if="wardList.length > 1" size="1em" class="ward__chevron">
                <ChevronDownOutline />
              </NIcon>
            </button>
          </template>
          <div class="ward-menu">
            <NSpin :show="switchingWard">
              <button
                v-for="w in wardList"
                :key="w.id"
                type="button"
                class="ward-menu__item"
                :class="{ active: w.id === currentWard?.id }"
                @click="onPickWard(w)"
              >
                {{ w.name }}
              </button>
            </NSpin>
          </div>
        </NPopover>
      </div>
      <div class="dash-top__spacer" />
      <DashSkinSwitcher />
      <NButton
        v-if="header.showLogout"
        class="logout"
        size="small"
        quaternary
        @click="onLogout"
      >
        退出
      </NButton>
    </header>
    <div class="dash-stage">
      <div v-if="store.mode.value === 'view' && !layoutReady" class="dash-stage__boot">
        <NSpin size="large" />
      </div>
      <DashCanvas v-else />
      <PanelInspector />
      <DashFab :current-ward-code="currentWard?.code" />
    </div>
    <DashFooter />
    <ScreenNoticeAck
      v-if="store.mode.value === 'view'"
      :ward-code="currentWard?.code || ''"
    />
  </div>
</template>

<style scoped>
.dash-shell {
  width: 100%;
  height: 100%;
  min-height: 100svh;
  display: flex;
  flex-direction: column;
  background: var(--canvas-bg);
  color: var(--text);
}

.dash-top {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 8px 16px;
  background: var(--chrome-bg);
  border-bottom: 1px solid var(--panel-border);
  color: var(--text-h);
}

.dash-top__main {
  display: flex;
  align-items: center;
  gap: 20px;
  min-width: 0;
  flex: 0 1 auto;
}

.hospital {
  margin: 0;
  font-weight: 700;
  letter-spacing: 0.04em;
  white-space: nowrap;
  color: var(--text-h);
}

.clock {
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
  color: var(--text);
}

.ward {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin: 0;
  padding: 0;
  border: none;
  background: transparent;
  color: var(--text-h);
  font-family: inherit;
  font-weight: inherit;
  line-height: inherit;
  cursor: pointer;
  white-space: nowrap;
  max-width: 220px;
}

.ward:not(.disabled):hover {
  opacity: 0.85;
  text-decoration: underline;
  text-underline-offset: 3px;
}

.ward.disabled {
  cursor: default;
  opacity: 0.7;
}

.ward span {
  overflow: hidden;
  text-overflow: ellipsis;
}

.ward__chevron {
  flex-shrink: 0;
  opacity: 0.7;
}

.ward-menu {
  min-width: 140px;
  max-width: 260px;
  max-height: 280px;
  overflow: auto;
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 4px 0;
}

.ward-menu__item {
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

.ward-menu__item:hover {
  background: rgba(var(--color-primary-rgb), 0.08);
}

.ward-menu__item.active {
  color: var(--accent);
  font-weight: 600;
  background: rgba(var(--color-primary-rgb), 0.1);
}

.dash-top__spacer {
  flex: 1 1 auto;
  min-width: 12px;
}

.logout {
  flex: 0 0 auto;
  margin-left: auto;
}

.dash-stage {
  position: relative;
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.dash-stage__boot {
  flex: 1 1 auto;
  display: flex;
  align-items: center;
  justify-content: center;
}
</style>
