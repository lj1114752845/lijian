<script setup lang="ts">
import { computed } from 'vue'
import {
  NColorPicker,
  NDivider,
  NForm,
  NFormItem,
  NInputNumber,
  NModal,
  NScrollbar,
  NSwitch,
  NText,
} from 'naive-ui'
import { useDashStore } from '../composables/useDashStore'
import type { DashHeaderStyle, DashHeaderTextStyle } from '../model/types'

const show = defineModel<boolean>('show', { default: false })
const store = useDashStore()

type TextKey = 'hospital' | 'clock' | 'ward'

function patchHeader(partial: Partial<DashHeaderStyle>) {
  store.updateCommon({
    header: { ...store.app.value.common.header, ...partial },
  })
}

function patchText(key: TextKey, patch: Partial<DashHeaderTextStyle>) {
  const header = store.app.value.common.header
  patchHeader({
    [key]: { ...header[key], ...patch },
  })
}

function bindSize(key: TextKey) {
  return computed({
    get: () => store.app.value.common.header[key].fontSize,
    set: (v: number | null) => {
      patchText(key, { fontSize: Math.max(12, Math.min(36, Math.round(v ?? 16))) })
    },
  })
}

function bindColor(key: TextKey) {
  return computed({
    get: () => store.app.value.common.header[key].color || null,
    set: (v: string | null) => patchText(key, { color: v || '' }),
  })
}

const visible = computed({
  get: () => store.app.value.common.header.visible,
  set: (v: boolean) => patchHeader({ visible: v }),
})

const showHospital = computed({
  get: () => store.app.value.common.header.showHospital,
  set: (v: boolean) => patchHeader({ showHospital: v }),
})

const showClock = computed({
  get: () => store.app.value.common.header.showClock,
  set: (v: boolean) => patchHeader({ showClock: v }),
})

const showWard = computed({
  get: () => store.app.value.common.header.showWard,
  set: (v: boolean) => patchHeader({ showWard: v }),
})

const showLogout = computed({
  get: () => store.app.value.common.header.showLogout,
  set: (v: boolean) => patchHeader({ showLogout: v }),
})

const hospitalSize = bindSize('hospital')
const hospitalColor = bindColor('hospital')
const clockSize = bindSize('clock')
const clockColor = bindColor('clock')
const wardSize = bindSize('ward')
const wardColor = bindColor('ward')
</script>

<template>
  <NModal
    v-model:show="show"
    preset="card"
    title="顶栏配置"
    style="width: 440px"
    :mask-closable="true"
  >
    <NScrollbar style="max-height: min(70vh, 640px)">
      <NForm label-placement="left" label-width="88" size="medium">
        <NFormItem label="显示顶栏">
          <NSwitch v-model:value="visible" />
        </NFormItem>
        <NFormItem label="医院名称">
          <NSwitch v-model:value="showHospital" />
        </NFormItem>
        <NFormItem label="时间">
          <NSwitch v-model:value="showClock" />
        </NFormItem>
        <NFormItem label="病区">
          <NSwitch v-model:value="showWard" />
        </NFormItem>
        <NFormItem label="退出">
          <NSwitch v-model:value="showLogout" />
        </NFormItem>

        <NDivider style="margin: 8px 0 14px" />
        <NText strong style="display: block; margin-bottom: 10px">医院名称样式</NText>
        <NFormItem label="字号">
          <NInputNumber v-model:value="hospitalSize" :min="12" :max="36" :step="1" style="width: 120px" />
        </NFormItem>
        <NFormItem label="颜色">
          <div class="color-row">
            <NColorPicker
              :value="hospitalColor"
              :show-alpha="false"
              :modes="['hex']"
              size="small"
              style="flex: 1"
              @update:value="(v) => (hospitalColor = v)"
            />
            <NText
              v-if="hospitalColor"
              depth="3"
              style="font-size: 12px; cursor: pointer"
              @click="hospitalColor = null"
            >
              恢复默认
            </NText>
          </div>
        </NFormItem>

        <NDivider style="margin: 8px 0 14px" />
        <NText strong style="display: block; margin-bottom: 10px">时间样式</NText>
        <NFormItem label="字号">
          <NInputNumber v-model:value="clockSize" :min="12" :max="36" :step="1" style="width: 120px" />
        </NFormItem>
        <NFormItem label="颜色">
          <div class="color-row">
            <NColorPicker
              :value="clockColor"
              :show-alpha="false"
              :modes="['hex']"
              size="small"
              style="flex: 1"
              @update:value="(v) => (clockColor = v)"
            />
            <NText
              v-if="clockColor"
              depth="3"
              style="font-size: 12px; cursor: pointer"
              @click="clockColor = null"
            >
              恢复默认
            </NText>
          </div>
        </NFormItem>

        <NDivider style="margin: 8px 0 14px" />
        <NText strong style="display: block; margin-bottom: 10px">病区样式</NText>
        <NFormItem label="字号">
          <NInputNumber v-model:value="wardSize" :min="12" :max="36" :step="1" style="width: 120px" />
        </NFormItem>
        <NFormItem label="颜色">
          <div class="color-row">
            <NColorPicker
              :value="wardColor"
              :show-alpha="false"
              :modes="['hex']"
              size="small"
              style="flex: 1"
              @update:value="(v) => (wardColor = v)"
            />
            <NText
              v-if="wardColor"
              depth="3"
              style="font-size: 12px; cursor: pointer"
              @click="wardColor = null"
            >
              恢复默认
            </NText>
          </div>
        </NFormItem>
      </NForm>
    </NScrollbar>
  </NModal>
</template>

<style scoped>
.color-row {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
}
</style>
