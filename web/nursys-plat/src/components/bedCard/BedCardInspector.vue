<script setup lang="ts">
import { computed } from 'vue'
import {
  NButton,
  NColorPicker,
  NDivider,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NScrollbar,
  NSelect,
  NText,
} from 'naive-ui'
import { applyRulePatch, composeBg, findRuleSet, parseBgStops } from '../../bedCard/styleRules'
import {
  careLevelLabels,
  carePreviewOptions,
  genderPreviewOptions,
} from '../../bedCard/previewOptions'
import { widgetTypeLabels } from '../../composables/useBedCardLayout'
import type {
  BedCardLayout,
  BedCardRow,
  BedCardWidget,
  BedCardWidgetStyle,
} from '../../types/bedCardLayout'

const props = defineProps<{
  draft: BedCardLayout
  selected: BedCardWidget | null
  previewRow: BedCardRow
  mockJson: string
  patchSelected: (patch: Partial<BedCardWidget>) => void
  patchSelectedStyle: (patch: Record<string, unknown>) => void
  patchBindKey: (key: string, value: string) => void
  patchRuleSet: (field: string, eq: string, patch: Partial<BedCardWidgetStyle>) => void
}>()

const emit = defineEmits<{
  'update:mockJson': [value: string]
  remove: []
  previewGender: [v: string | null]
  previewCare: [v: string | null]
  applyMock: []
}>()

const showGenderColors = computed(
  () => props.selected?.type === 'ageGender' || props.selected?.type === 'name',
)
const showCareColors = computed(() => props.selected?.type === 'careLevel')
const showBaseColor = computed(
  () => !!props.selected && !showGenderColors.value && !showCareColors.value,
)

function ruleSet(field: string, eq: string): Partial<BedCardWidgetStyle> {
  return findRuleSet(props.selected?.style, field, eq)
}

function cardBgStops(eq: 'male' | 'female') {
  return parseBgStops(findRuleSet(props.draft.cardStyle, 'gender', eq).background)
}

function setCardBgStop(eq: 'male' | 'female', which: 'top' | 'bottom', color: string | null) {
  const cur = cardBgStops(eq)
  const fallback = which === 'top' ? cur.bottom : cur.top
  const top = which === 'top' ? color || fallback : cur.top || color
  const bottom = which === 'bottom' ? color || fallback : cur.bottom || color
  if (!top && !bottom) {
    props.draft.cardStyle = applyRulePatch(props.draft.cardStyle, 'gender', eq, {
      background: undefined,
    })
    return
  }
  const t = top || bottom!
  const b = bottom || top!
  props.draft.cardStyle = applyRulePatch(props.draft.cardStyle, 'gender', eq, {
    background: composeBg(t, b),
  })
}
</script>

<template>
  <aside class="inspector">
    <div class="inspector-tools">
      <div class="aside-title">属性</div>
      <NButton size="small" type="error" secondary :disabled="!selected" @click="emit('remove')">
        删除选中
      </NButton>
    </div>
    <NScrollbar class="pane-scroll">
      <div class="inspector-inner">
        <template v-if="!selected">
          <NText strong>卡片</NText>
          <NForm label-placement="left" label-width="72" size="small">
            <NFormItem label="卡宽">
              <NInputNumber v-model:value="draft.width" :min="160" :max="640" />
            </NFormItem>
            <NFormItem label="卡高">
              <NInputNumber v-model:value="draft.height" :min="120" :max="480" />
            </NFormItem>
            <NFormItem label="圆角">
              <NInputNumber v-model:value="draft.borderRadius" :min="0" :max="32" />
            </NFormItem>
            <NFormItem label="预览性别">
              <NSelect
                size="small"
                :value="previewRow.gender || 'male'"
                :options="genderPreviewOptions"
                @update:value="(v) => emit('previewGender', v)"
              />
            </NFormItem>
            <NFormItem label="男卡·上">
              <NColorPicker
                :value="cardBgStops('male').top"
                :show-alpha="false"
                :modes="['hex']"
                size="small"
                style="width: 100%"
                @update:value="(v) => setCardBgStop('male', 'top', v)"
              />
            </NFormItem>
            <NFormItem label="男卡·下">
              <NColorPicker
                :value="cardBgStops('male').bottom"
                :show-alpha="false"
                :modes="['hex']"
                size="small"
                style="width: 100%"
                @update:value="(v) => setCardBgStop('male', 'bottom', v)"
              />
            </NFormItem>
            <NFormItem label="女卡·上">
              <NColorPicker
                :value="cardBgStops('female').top"
                :show-alpha="false"
                :modes="['hex']"
                size="small"
                style="width: 100%"
                @update:value="(v) => setCardBgStop('female', 'top', v)"
              />
            </NFormItem>
            <NFormItem label="女卡·下">
              <NColorPicker
                :value="cardBgStops('female').bottom"
                :show-alpha="false"
                :modes="['hex']"
                size="small"
                style="width: 100%"
                @update:value="(v) => setCardBgStop('female', 'bottom', v)"
              />
            </NFormItem>
          </NForm>
          <NText depth="3" class="inspector-hint">点画布空白保持此处；点组件进入组件配置</NText>
        </template>

        <template v-else>
          <NText strong>组件 · {{ widgetTypeLabels[selected.type] }}</NText>
          <NForm label-placement="left" label-width="72" size="small">
            <NFormItem label="标签">
              <NInput :value="selected.label" @update:value="(v) => patchSelected({ label: v })" />
            </NFormItem>
            <NFormItem label="X">
              <NInputNumber
                :value="selected.x"
                :min="0"
                @update:value="(v) => patchSelected({ x: v ?? 0 })"
              />
            </NFormItem>
            <NFormItem label="Y">
              <NInputNumber
                :value="selected.y"
                :min="0"
                @update:value="(v) => patchSelected({ y: v ?? 0 })"
              />
            </NFormItem>
            <NFormItem label="宽">
              <NInputNumber
                :value="selected.w"
                :min="8"
                @update:value="(v) => patchSelected({ w: v ?? 8 })"
              />
            </NFormItem>
            <NFormItem label="高">
              <NInputNumber
                :value="selected.h ?? null"
                :min="8"
                clearable
                placeholder="自适应"
                @update:value="(v) => patchSelected({ h: v == null ? undefined : v })"
              />
            </NFormItem>
            <NFormItem v-if="selected.type !== 'ageGender'" label="绑定">
              <NInput
                :value="selected.bind ?? ''"
                placeholder="属性名，可尚不存在"
                @update:value="(v) => patchSelected({ bind: v })"
              />
            </NFormItem>
            <template v-if="selected.type === 'ageGender'">
              <NFormItem label="年龄键">
                <NInput
                  :value="selected.binds?.age ?? 'age'"
                  @update:value="(v) => patchBindKey('age', v)"
                />
              </NFormItem>
              <NFormItem label="性别键">
                <NInput
                  :value="selected.binds?.gender ?? 'gender'"
                  @update:value="(v) => patchBindKey('gender', v)"
                />
              </NFormItem>
            </template>
            <NFormItem label="字号">
              <NInputNumber
                :value="selected.style?.fontSize ?? null"
                :min="10"
                :max="48"
                clearable
                @update:value="(v) => patchSelectedStyle({ fontSize: v ?? undefined })"
              />
            </NFormItem>
            <NFormItem label="字重">
              <NInputNumber
                :value="selected.style?.fontWeight ?? null"
                :min="400"
                :max="900"
                :step="100"
                clearable
                @update:value="(v) => patchSelectedStyle({ fontWeight: v ?? undefined })"
              />
            </NFormItem>
            <NFormItem v-if="showBaseColor" label="颜色">
              <NColorPicker
                :value="selected.style?.color || null"
                :show-alpha="false"
                :modes="['hex']"
                size="small"
                style="width: 100%"
                @update:value="(v) => patchSelectedStyle({ color: v || undefined })"
              />
            </NFormItem>
            <NFormItem v-if="showBaseColor" label="背景">
              <NColorPicker
                :value="selected.style?.background || null"
                :show-alpha="true"
                :modes="['hex']"
                size="small"
                style="width: 100%"
                @update:value="(v) => patchSelectedStyle({ background: v || undefined })"
              />
            </NFormItem>
            <template v-if="showGenderColors">
              <NFormItem label="预览性别">
                <NSelect
                  size="small"
                  :value="previewRow.gender || 'male'"
                  :options="genderPreviewOptions"
                  @update:value="(v) => emit('previewGender', v)"
                />
              </NFormItem>
              <NFormItem label="男·字色">
                <NColorPicker
                  :value="ruleSet('gender', 'male').color || null"
                  :show-alpha="false"
                  :modes="['hex']"
                  size="small"
                  style="width: 100%"
                  @update:value="(v) => patchRuleSet('gender', 'male', { color: v || undefined })"
                />
              </NFormItem>
              <NFormItem label="女·字色">
                <NColorPicker
                  :value="ruleSet('gender', 'female').color || null"
                  :show-alpha="false"
                  :modes="['hex']"
                  size="small"
                  style="width: 100%"
                  @update:value="(v) => patchRuleSet('gender', 'female', { color: v || undefined })"
                />
              </NFormItem>
              <template v-if="selected.type === 'ageGender'">
                <NFormItem label="男·底色">
                  <NColorPicker
                    :value="ruleSet('gender', 'male').background || null"
                    :show-alpha="true"
                    :modes="['hex']"
                    size="small"
                    style="width: 100%"
                    @update:value="
                      (v) => patchRuleSet('gender', 'male', { background: v || undefined })
                    "
                  />
                </NFormItem>
                <NFormItem label="女·底色">
                  <NColorPicker
                    :value="ruleSet('gender', 'female').background || null"
                    :show-alpha="true"
                    :modes="['hex']"
                    size="small"
                    style="width: 100%"
                    @update:value="
                      (v) => patchRuleSet('gender', 'female', { background: v || undefined })
                    "
                  />
                </NFormItem>
              </template>
            </template>
            <template v-if="showCareColors">
              <p class="aside-hint">
                运行时以元数据 NURSE_LEVEL.reserved1 为准；下方规则色仅作设计预览兜底。
              </p>
              <NFormItem label="预览级别">
                <NSelect
                  size="small"
                  :value="previewRow.careLevelCode || 'SPECIAL'"
                  :options="carePreviewOptions"
                  @update:value="(v) => emit('previewCare', v)"
                />
              </NFormItem>
              <template v-for="lv in careLevelLabels" :key="lv.eq">
                <NFormItem :label="`${lv.label}·字`">
                  <NColorPicker
                    :value="ruleSet('careLevelCode', lv.eq).color || null"
                    :show-alpha="false"
                    :modes="['hex']"
                    size="small"
                    style="width: 100%"
                    @update:value="
                      (v) => patchRuleSet('careLevelCode', lv.eq, { color: v || undefined })
                    "
                  />
                </NFormItem>
                <NFormItem :label="`${lv.label}·底`">
                  <NColorPicker
                    :value="ruleSet('careLevelCode', lv.eq).background || null"
                    :show-alpha="false"
                    :modes="['hex']"
                    size="small"
                    style="width: 100%"
                    @update:value="
                      (v) =>
                        patchRuleSet('careLevelCode', lv.eq, { background: v || undefined })
                    "
                  />
                </NFormItem>
              </template>
            </template>
          </NForm>
        </template>

        <NDivider />
        <div class="aside-title">预览样本（高级）</div>
        <NInput
          :value="mockJson"
          type="textarea"
          :rows="8"
          placeholder="完整文本内容"
          @update:value="(v) => emit('update:mockJson', v)"
        />
        <NButton class="mock-btn" block secondary @click="emit('applyMock')">应用到预览</NButton>
      </div>
    </NScrollbar>
  </aside>
</template>

<style scoped>
.inspector {
  background: var(--color-surface);
  border-radius: 12px;
  padding: 12px;
  box-shadow: 0 8px 20px var(--card-shadow);
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.aside-title {
  font-weight: 700;
  margin-bottom: 10px;
  flex-shrink: 0;
}

.aside-hint {
  margin: 0 0 10px;
  font-size: 12px;
  line-height: 1.4;
  color: var(--color-text-muted);
}

.pane-scroll {
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
}

.inspector-tools {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
}

.inspector-tools .aside-title {
  margin-bottom: 0;
}

.inspector-inner {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding-right: 4px;
}

.inspector-hint {
  font-size: 12px;
}

.mock-btn {
  margin-top: 8px;
}

@media (max-width: 960px) {
  .inspector {
    max-height: 48vh;
  }
}
</style>
