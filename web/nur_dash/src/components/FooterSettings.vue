<script setup lang="ts">
import { computed } from 'vue'
import {
  NColorPicker,
  NDivider,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NModal,
  NScrollbar,
  NSwitch,
  NText,
} from 'naive-ui'
import { useDashStore } from '../composables/useDashStore'
import type { DashFooterStyle } from '../model/types'

const show = defineModel<boolean>('show', { default: false })
const store = useDashStore()

function patch(partial: Partial<DashFooterStyle>) {
  store.updateCommon({
    footer: { ...store.app.value.common.footer, ...partial },
  })
}

const visible = computed({
  get: () => store.app.value.common.footer.visible,
  set: (v: boolean) => patch({ visible: v }),
})

const showMarquee = computed({
  get: () => store.app.value.common.footer.showMarquee,
  set: (v: boolean) => patch({ showMarquee: v }),
})

const showPageSwitch = computed({
  get: () => store.app.value.common.footer.showPageSwitch,
  set: (v: boolean) => patch({ showPageSwitch: v }),
})

const marqueeText = computed({
  get: () => store.app.value.common.footer.marqueeText,
  set: (v: string) => patch({ marqueeText: v }),
})

const marqueeFontSize = computed({
  get: () => store.app.value.common.footer.marqueeFontSize,
  set: (v: number | null) =>
    patch({ marqueeFontSize: Math.max(12, Math.min(36, Math.round(v ?? 14))) }),
})

const marqueeColor = computed({
  get: () => store.app.value.common.footer.marqueeColor || null,
  set: (v: string | null) => patch({ marqueeColor: v || '' }),
})

const marqueeSpeedSec = computed({
  get: () => store.app.value.common.footer.marqueeSpeedSec,
  set: (v: number | null) =>
    patch({ marqueeSpeedSec: Math.max(8, Math.min(120, Math.round(v ?? 28))) }),
})
</script>

<template>
  <NModal
    v-model:show="show"
    preset="card"
    title="底栏配置"
    style="width: 480px"
    :mask-closable="true"
  >
    <NScrollbar style="max-height: min(70vh, 640px)">
      <NForm label-placement="left" label-width="96" size="medium">
        <NFormItem label="显示底栏">
          <NSwitch v-model:value="visible" />
        </NFormItem>
        <NFormItem label="跑马条">
          <NSwitch v-model:value="showMarquee" />
        </NFormItem>
        <NFormItem label="页面切换">
          <NSwitch v-model:value="showPageSwitch" />
        </NFormItem>

        <NDivider style="margin: 4px 0 14px" />
        <NText strong style="display: block; margin-bottom: 10px">跑马条文案</NText>
        <NFormItem label="内容">
          <NInput
            v-model:value="marqueeText"
            type="textarea"
            :rows="3"
            placeholder="滚动显示的文字"
            maxlength="500"
            show-count
          />
        </NFormItem>
        <NFormItem label="字号">
          <NInputNumber
            v-model:value="marqueeFontSize"
            :min="12"
            :max="36"
            :step="1"
            style="width: 120px"
          />
        </NFormItem>
        <NFormItem label="颜色">
          <div class="color-row">
            <NColorPicker
              :value="marqueeColor"
              :show-alpha="false"
              :modes="['hex']"
              size="small"
              style="flex: 1"
              @update:value="(v) => (marqueeColor = v)"
            />
            <NText
              v-if="marqueeColor"
              depth="3"
              style="font-size: 12px; cursor: pointer"
              @click="marqueeColor = null"
            >
              恢复默认
            </NText>
          </div>
        </NFormItem>
        <NFormItem label="滚动时长">
          <NInputNumber
            v-model:value="marqueeSpeedSec"
            :min="8"
            :max="120"
            :step="1"
            style="width: 120px"
          >
            <template #suffix>秒</template>
          </NInputNumber>
          <NText depth="3" style="margin-left: 8px; font-size: 12px">越大越慢</NText>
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
