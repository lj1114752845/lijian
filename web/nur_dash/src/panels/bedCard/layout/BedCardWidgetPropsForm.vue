<script setup lang="ts">
import {
  NColorPicker,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NSelect,
  NText,
  type SelectOption,
} from 'naive-ui'
import { widgetTypeLabels } from './widgets'
import type { BedCardRow, BedCardWidget, BedCardWidgetStyle } from './types'

const props = defineProps<{
  selected: BedCardWidget
  previewRow: BedCardRow
  showBaseColor: boolean
  showGenderColors: boolean
  showCareColors: boolean
  patchSelected: (patch: Partial<BedCardWidget>) => void
  patchSelectedStyle: (patch: Record<string, unknown>) => void
  ruleSet: (field: string, eq: string) => Partial<BedCardWidgetStyle>
  patchRuleSet: (field: string, eq: string, patch: Partial<BedCardWidgetStyle>) => void
  onPreviewGender: (v: string | null) => void
  onPreviewCare: (v: string | null) => void
}>()

const genderPreviewOptions: SelectOption[] = [
  { label: '男', value: 'male' },
  { label: '女', value: 'female' },
]

const carePreviewOptions: SelectOption[] = [
  { label: '特级', value: 'SPECIAL' },
  { label: 'Ⅰ级', value: 'I' },
  { label: 'Ⅱ级', value: 'II' },
  { label: 'Ⅲ级', value: 'III' },
]

const careLevelLabels: { eq: string; label: string }[] = [
  { eq: 'SPECIAL', label: '特级' },
  { eq: 'I', label: 'Ⅰ级' },
  { eq: 'II', label: 'Ⅱ级' },
  { eq: 'III', label: 'Ⅲ级' },
]
</script>

<template>
  <NText strong>组件 · {{ widgetTypeLabels[props.selected.type] }}</NText>
  <NForm label-placement="left" label-width="72" size="small">
    <NFormItem label="X">
      <NInputNumber :value="props.selected.x" @update:value="(v) => props.patchSelected({ x: v ?? 0 })" />
    </NFormItem>
    <NFormItem label="Y">
      <NInputNumber :value="props.selected.y" @update:value="(v) => props.patchSelected({ y: v ?? 0 })" />
    </NFormItem>
    <NFormItem label="宽">
      <NInputNumber :value="props.selected.w" @update:value="(v) => props.patchSelected({ w: v ?? 40 })" />
    </NFormItem>
    <NFormItem label="高">
      <NInputNumber
        :value="props.selected.h ?? null"
        clearable
        @update:value="(v) => props.patchSelected({ h: v == null ? undefined : v })"
      />
    </NFormItem>
    <NFormItem v-if="props.selected.type !== 'ageGender'" label="绑定">
      <NInput
        :value="props.selected.bind ?? ''"
        @update:value="(v) => props.patchSelected({ bind: v })"
      />
    </NFormItem>
    <NFormItem label="字号">
      <NInputNumber
        :value="props.selected.style?.fontSize ?? null"
        clearable
        @update:value="(v) => props.patchSelectedStyle({ fontSize: v ?? undefined })"
      />
    </NFormItem>
    <NFormItem label="字重">
      <NInputNumber
        :value="props.selected.style?.fontWeight ?? null"
        :step="100"
        clearable
        @update:value="(v) => props.patchSelectedStyle({ fontWeight: v ?? undefined })"
      />
    </NFormItem>
    <NFormItem v-if="props.showBaseColor" label="颜色">
      <NColorPicker
        :value="props.selected.style?.color || null"
        :show-alpha="false"
        :modes="['hex']"
        size="small"
        style="width: 100%"
        @update:value="(v) => props.patchSelectedStyle({ color: v || undefined })"
      />
    </NFormItem>
    <template v-if="props.showGenderColors">
      <NFormItem label="预览性别">
        <NSelect
          size="small"
          :value="props.previewRow.gender || 'male'"
          :options="genderPreviewOptions"
          @update:value="props.onPreviewGender"
        />
      </NFormItem>
      <NFormItem label="男·字色">
        <NColorPicker
          :value="props.ruleSet('gender', 'male').color || null"
          :show-alpha="false"
          :modes="['hex']"
          size="small"
          style="width: 100%"
          @update:value="(v) => props.patchRuleSet('gender', 'male', { color: v || undefined })"
        />
      </NFormItem>
      <NFormItem label="女·字色">
        <NColorPicker
          :value="props.ruleSet('gender', 'female').color || null"
          :show-alpha="false"
          :modes="['hex']"
          size="small"
          style="width: 100%"
          @update:value="(v) => props.patchRuleSet('gender', 'female', { color: v || undefined })"
        />
      </NFormItem>
      <template v-if="props.selected.type === 'ageGender'">
        <NFormItem label="男·底色">
          <NColorPicker
            :value="props.ruleSet('gender', 'male').background || null"
            :show-alpha="true"
            :modes="['hex']"
            size="small"
            style="width: 100%"
            @update:value="(v) => props.patchRuleSet('gender', 'male', { background: v || undefined })"
          />
        </NFormItem>
        <NFormItem label="女·底色">
          <NColorPicker
            :value="props.ruleSet('gender', 'female').background || null"
            :show-alpha="true"
            :modes="['hex']"
            size="small"
            style="width: 100%"
            @update:value="(v) => props.patchRuleSet('gender', 'female', { background: v || undefined })"
          />
        </NFormItem>
      </template>
    </template>
    <template v-if="props.showCareColors">
      <NFormItem label="预览级别">
        <NSelect
          size="small"
          :value="props.previewRow.careLevelCode || 'SPECIAL'"
          :options="carePreviewOptions"
          @update:value="props.onPreviewCare"
        />
      </NFormItem>
      <template v-for="lv in careLevelLabels" :key="lv.eq">
        <NFormItem :label="`${lv.label}·字`">
          <NColorPicker
            :value="props.ruleSet('careLevelCode', lv.eq).color || null"
            :show-alpha="false"
            :modes="['hex']"
            size="small"
            style="width: 100%"
            @update:value="(v) => props.patchRuleSet('careLevelCode', lv.eq, { color: v || undefined })"
          />
        </NFormItem>
        <NFormItem :label="`${lv.label}·底`">
          <NColorPicker
            :value="props.ruleSet('careLevelCode', lv.eq).background || null"
            :show-alpha="false"
            :modes="['hex']"
            size="small"
            style="width: 100%"
            @update:value="(v) => props.patchRuleSet('careLevelCode', lv.eq, { background: v || undefined })"
          />
        </NFormItem>
      </template>
    </template>
  </NForm>
</template>
