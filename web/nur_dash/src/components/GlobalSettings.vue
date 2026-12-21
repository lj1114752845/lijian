<script setup lang="ts">
import { computed } from 'vue'
import {
  NForm,
  NFormItem,
  NInputNumber,
  NModal,
  NScrollbar,
  NSpace,
  NText,
} from 'naive-ui'
import { useDashStore } from '../composables/useDashStore'
import { dashSkins, type DashSkinId } from '../skins'

const show = defineModel<boolean>('show', { default: false })
const store = useDashStore()

const skinId = computed({
  get: () => store.app.value.common.theme,
  set: (v: DashSkinId) => store.updateCommon({ theme: v }),
})

const gap = computed({
  get: () => store.app.value.common.margin[0],
  set: (v: number | null) => {
    const n = Math.max(0, Math.min(24, Math.round(v ?? 0)))
    store.updateCommon({ margin: [n, n] })
  },
})

const scrollSec = computed({
  get: () => store.app.value.common.autoScrollIntervalSec,
  set: (v: number | null) => {
    store.updateCommon({
      autoScrollIntervalSec: Math.max(0, Math.min(3600, Math.round(v ?? 0))),
    })
  },
})

const refreshSec = computed({
  get: () => store.app.value.common.autoRefreshIntervalSec,
  set: (v: number | null) => {
    store.updateCommon({
      autoRefreshIntervalSec: Math.max(0, Math.min(3600, Math.round(v ?? 0))),
    })
  },
})
</script>

<template>
  <NModal
    v-model:show="show"
    preset="card"
    title="全局配置"
    style="width: 480px"
    :mask-closable="true"
  >
    <NScrollbar style="max-height: min(70vh, 640px)">
      <NForm label-placement="left" label-width="100" size="medium">
        <NFormItem label="皮肤">
          <div class="skin-grid">
            <button
              v-for="s in dashSkins"
              :key="s.id"
              type="button"
              class="skin-chip"
              :class="{ active: skinId === s.id }"
              @click="skinId = s.id"
            >
              <i class="skin-chip__swatch" :style="{ background: s.swatch }" />
              <span>{{ s.name }}</span>
            </button>
          </div>
        </NFormItem>
        <NFormItem label="面板间距">
          <NSpace align="center">
            <NInputNumber v-model:value="gap" :min="0" :max="24" :step="1" style="width: 120px" />
            <NText depth="3">px（0 = 贴合）</NText>
          </NSpace>
        </NFormItem>
        <NFormItem label="自动滚动">
          <NSpace align="center">
            <NInputNumber
              v-model:value="scrollSec"
              :min="0"
              :max="3600"
              :step="1"
              style="width: 120px"
            />
            <NText depth="3">秒（床位卡/列表；0 = 关）</NText>
          </NSpace>
        </NFormItem>
        <NFormItem label="自动刷新">
          <NSpace align="center">
            <NInputNumber
              v-model:value="refreshSec"
              :min="0"
              :max="3600"
              :step="1"
              style="width: 120px"
            />
            <NText depth="3">秒（床位卡/列表；0 = 关）</NText>
          </NSpace>
        </NFormItem>
      </NForm>
    </NScrollbar>
  </NModal>
</template>

<style scoped>
.skin-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
  width: 100%;
}

.skin-chip {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid var(--panel-border);
  background: var(--panel-body-bg);
  color: var(--text-h);
  cursor: pointer;
  font-size: 13px;
}

.skin-chip.active {
  border-color: var(--accent);
  box-shadow: 0 0 0 1px var(--accent);
}

.skin-chip__swatch {
  width: 16px;
  height: 16px;
  border-radius: 50%;
  border: 1px solid rgba(0, 0, 0, 0.12);
  flex: 0 0 auto;
}
</style>
