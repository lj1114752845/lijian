<script setup lang="ts">
import { NButton, NInput, NTag } from 'naive-ui'
import type { AdverseFishbone } from '../api/adverse'
import type { CatView } from './adverseFishboneLayout'

const props = defineProps<{
  catViews: CatView[]
  bone: AdverseFishbone
  drafts: Record<string, string>
  presets: AdverseFishbone | null
  readonly: boolean
  softOf: (color: string) => string
  catCssVars: (color: string) => Record<string, string>
}>()

const emit = defineEmits<{
  remove: [code: string, idx: number]
  append: [code: string, text: string]
  add: [code: string]
}>()

function presetOf(code: string): string[] {
  return props.presets?.[code] || []
}
</script>

<template>
  <div class="cats">
    <div
      v-for="cat in props.catViews"
      :key="cat.code"
      class="cat-card"
      :style="props.catCssVars(cat.color)"
    >
      <div class="cat-head">
        <span class="cat-name">{{ cat.name }}</span>
        <span class="cat-count">{{ (props.bone[cat.code] || []).length }}</span>
      </div>
      <div class="causes">
        <NTag
          v-for="(item, idx) in props.bone[cat.code] || []"
          :key="`${cat.code}-${idx}`"
          size="small"
          :closable="!props.readonly"
          :bordered="false"
          :color="{ color: props.softOf(cat.color), textColor: cat.color }"
          @close="emit('remove', cat.code, idx)"
        >
          {{ item }}
        </NTag>
        <span v-if="!(props.bone[cat.code] || []).length" class="empty">暂无因素</span>
      </div>
      <div v-if="!props.readonly && presetOf(cat.code).length" class="presets">
        <button
          v-for="item in presetOf(cat.code)"
          :key="item"
          type="button"
          class="preset"
          :class="{ on: (props.bone[cat.code] || []).includes(item) }"
          :disabled="(props.bone[cat.code] || []).includes(item)"
          @click="emit('append', cat.code, item)"
        >
          {{ item }}
        </button>
      </div>
      <div v-if="!props.readonly" class="add-row">
        <NInput
          v-model:value="props.drafts[cat.code]"
          size="small"
          :placeholder="`添加${cat.name}因素`"
          maxlength="80"
          @keyup.enter="emit('add', cat.code)"
        />
        <NButton size="small" type="primary" ghost @click="emit('add', cat.code)">添加</NButton>
      </div>
    </div>
  </div>
</template>

<style scoped>
.cats {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
  gap: 10px;
}

.cat-card {
  border: 1px solid var(--cat-border-28);
  border-radius: 12px;
  padding: 10px 12px;
  background: linear-gradient(180deg, var(--cat-soft) 0%, var(--color-surface) 42%);
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-height: 118px;
  box-shadow: 0 4px 12px rgba(var(--cat-rgb), 0.1);
}

.cat-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.cat-name {
  font-size: 13px;
  font-weight: 800;
  color: var(--cat);
}

.cat-count {
  min-width: 22px;
  height: 22px;
  padding: 0 6px;
  border-radius: 999px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 800;
  color: var(--cat);
  background: var(--color-surface);
  border: 1px solid rgba(var(--cat-rgb), 0.35);
}

.causes {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  min-height: 28px;
  align-content: flex-start;
}

.empty {
  font-size: 12px;
  color: var(--color-text-muted);
}

.presets {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.preset {
  margin: 0;
  padding: 2px 8px;
  border-radius: 999px;
  border: 1px dashed var(--cat-border-55);
  background: var(--color-surface);
  color: var(--cat);
  font-size: 12px;
  line-height: 1.4;
  cursor: pointer;
}

.preset:hover:not(:disabled) {
  background: var(--cat-soft);
}

.preset.on,
.preset:disabled {
  cursor: default;
  opacity: 0.45;
}

.add-row {
  display: flex;
  gap: 6px;
  margin-top: auto;
}
</style>
