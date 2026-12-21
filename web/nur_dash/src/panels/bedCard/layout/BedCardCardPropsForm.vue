<script setup lang="ts">
import {
  NColorPicker,
  NForm,
  NFormItem,
  NInputNumber,
  NSelect,
  NText,
  type SelectOption,
} from 'naive-ui'
import type { BedCardLayout, BedCardRow } from './types'

const props = defineProps<{
  layout: BedCardLayout
  previewRow: BedCardRow
  cardBgStops: (eq: 'male' | 'female') => { top: string | null; bottom: string | null }
  setCardBgStop: (eq: 'male' | 'female', which: 'top' | 'bottom', color: string | null) => void
  onPreviewGender: (v: string | null) => void
}>()

const genderPreviewOptions: SelectOption[] = [
  { label: '男', value: 'male' },
  { label: '女', value: 'female' },
]
</script>

<template>
  <NText strong>卡片</NText>
  <NForm label-placement="left" label-width="72" size="small">
    <NFormItem label="卡宽">
      <NInputNumber v-model:value="props.layout.width" :min="160" :max="480" />
    </NFormItem>
    <NFormItem label="卡高">
      <NInputNumber v-model:value="props.layout.height" :min="120" :max="400" />
    </NFormItem>
    <NFormItem label="圆角">
      <NInputNumber v-model:value="props.layout.borderRadius" :min="0" :max="24" />
    </NFormItem>
    <NFormItem label="预览性别">
      <NSelect
        size="small"
        :value="props.previewRow.gender || 'male'"
        :options="genderPreviewOptions"
        @update:value="props.onPreviewGender"
      />
    </NFormItem>
    <NFormItem label="男卡·上">
      <NColorPicker
        :value="props.cardBgStops('male').top"
        :show-alpha="false"
        :modes="['hex']"
        size="small"
        style="width: 100%"
        @update:value="(v) => props.setCardBgStop('male', 'top', v)"
      />
    </NFormItem>
    <NFormItem label="男卡·下">
      <NColorPicker
        :value="props.cardBgStops('male').bottom"
        :show-alpha="false"
        :modes="['hex']"
        size="small"
        style="width: 100%"
        @update:value="(v) => props.setCardBgStop('male', 'bottom', v)"
      />
    </NFormItem>
    <NFormItem label="女卡·上">
      <NColorPicker
        :value="props.cardBgStops('female').top"
        :show-alpha="false"
        :modes="['hex']"
        size="small"
        style="width: 100%"
        @update:value="(v) => props.setCardBgStop('female', 'top', v)"
      />
    </NFormItem>
    <NFormItem label="女卡·下">
      <NColorPicker
        :value="props.cardBgStops('female').bottom"
        :show-alpha="false"
        :modes="['hex']"
        size="small"
        style="width: 100%"
        @update:value="(v) => props.setCardBgStop('female', 'bottom', v)"
      />
    </NFormItem>
  </NForm>
  <NText depth="3" style="font-size: 12px">点画布空白保持此处；点组件进入组件配置</NText>
</template>
