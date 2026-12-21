<script setup lang="ts">
import { computed, reactive, useId, watch } from 'vue'
import { hexToRgbChannels, mixHex } from '../../../chrome108Color'
import type { AdverseFishbone, AdverseFishboneCategory } from '../api/adverse'
import AdverseFishboneCats from './AdverseFishboneCats.vue'
import {
  type CatView,
  type CauseMark,
  HEAD_HALF_H,
  HEAD_TIP,
  VIEW_H,
  computeCauseMarks,
  computeLayout,
  computeRibs,
  truncate,
} from './adverseFishboneLayout'

/** 避免同页多实例 / base URL 导致 url(#id) 渐变失效，主骨画不出来 */
const uid = useId().replace(/[^a-zA-Z0-9_-]/g, '')
const gid = {
  spine: `fb-spine-${uid}`,
  head: `fb-head-${uid}`,
  soft: `fb-soft-${uid}`,
  dots: `fb-dots-${uid}`,
}

/** 分类未配 color 时轮换；非内置分类定义，仅展示色板 */
const FALLBACK_COLORS = [
  '#38bdf8',
  '#2dd4bf',
  '#fbbf24',
  '#818cf8',
  '#34d399',
  '#f472b6',
  '#fb923c',
  '#a78bfa',
]

const model = defineModel<AdverseFishbone | null>({ default: null })

const props = withDefaults(
  defineProps<{
    /** 分类清单（系统配置）；空则无可填卡片 */
    categories?: AdverseFishboneCategory[]
    /** 常见因素，按分类码点选 */
    presets?: AdverseFishbone | null
    problemLabel?: string
    readonly?: boolean
  }>(),
  {
    categories: () => [],
    presets: null,
    problemLabel: '问题',
    readonly: false,
  },
)

const bone = reactive<AdverseFishbone>({})
const drafts = reactive<Record<string, string>>({})

const catViews = computed<CatView[]>(() => {
  const sorted = [...(props.categories || [])].sort(
    (a, b) => a.sortNo - b.sortNo || a.code.localeCompare(b.code),
  )
  const mid = Math.ceil(sorted.length / 2)
  return sorted.map((c, i) => ({
    code: c.code,
    name: c.name,
    side: (i < mid ? 'top' : 'bottom') as 'top' | 'bottom',
    color: (c.color || '').trim() || FALLBACK_COLORS[i % FALLBACK_COLORS.length],
  }))
})

function themeHex(name: string, fallback: string): string {
  if (typeof document === 'undefined') return fallback
  const v = getComputedStyle(document.documentElement).getPropertyValue(name).trim()
  return v || fallback
}

function softOf(accent: string): string {
  return mixHex(accent, themeHex('--color-surface', '#ffffff'), 0.22)
}

function catCssVars(color: string): Record<string, string> {
  const surface = themeHex('--color-surface', '#ffffff')
  const border = themeHex('--color-border', '#d5e3ec')
  return {
    '--cat': color,
    '--cat-rgb': hexToRgbChannels(color),
    '--cat-soft': mixHex(color, surface, 0.22),
    '--cat-border-28': mixHex(color, border, 0.28),
    '--cat-border-55': mixHex(color, border, 0.55),
  }
}

function syncBoneShape() {
  const codes = catViews.value.map((c) => c.code)
  for (const code of Object.keys(bone)) {
    if (!codes.includes(code)) delete bone[code]
  }
  for (const code of codes) {
    if (!Array.isArray(bone[code])) bone[code] = []
    if (drafts[code] == null) drafts[code] = ''
  }
  for (const code of Object.keys(drafts)) {
    if (!codes.includes(code)) delete drafts[code]
  }
}

watch(
  () => [model.value, props.categories] as const,
  () => {
    syncBoneShape()
    const src = model.value || {}
    for (const cat of catViews.value) {
      bone[cat.code] = [...(src[cat.code] || [])]
    }
  },
  { immediate: true, deep: true },
)

function publish() {
  const out: AdverseFishbone = {}
  for (const cat of catViews.value) {
    out[cat.code] = [...(bone[cat.code] || [])]
  }
  model.value = out
}

function addCause(code: string) {
  const text = (drafts[code] || '').trim()
  if (!text) return
  appendCause(code, text)
  drafts[code] = ''
}

function appendCause(code: string, text: string) {
  const t = text.trim()
  if (!t) return
  const cur = bone[code] || []
  if (cur.includes(t)) return
  bone[code] = [...cur, t].slice(0, 20)
  publish()
}

function removeCause(code: string, idx: number) {
  bone[code] = (bone[code] || []).filter((_, i) => i !== idx)
  publish()
}

const layout = computed(() => computeLayout(catViews.value, bone))
const ribs = computed(() => computeRibs(catViews.value, bone, layout.value, softOf))
const causeMarks = computed(() => computeCauseMarks(ribs.value, layout.value.spineY))

const spineY = computed(() => layout.value.spineY)
const headX = computed(() => layout.value.headX)
const tailX = computed(() => layout.value.tailX)
const viewBox = computed(() => `0 0 ${layout.value.width} ${layout.value.height}`)

const problemText = computed(() => truncate(props.problemLabel || '问题', 9))
const totalFactors = computed(() =>
  catViews.value.reduce((sum, c) => sum + (bone[c.code]?.length || 0), 0),
)

function onCauseClick(m: CauseMark) {
  if (props.readonly) return
  removeCause(m.key, m.idx)
}
</script>

<template>
  <div class="fishbone" :class="{ readonly: props.readonly }">
    <div v-if="!catViews.length" class="empty-cats">
      尚未配置鱼骨分类。请在系统参数中维护分组 QC_CATEGORY（一行一个分类）。
    </div>
    <template v-else>
      <div class="diagram-panel">
        <div class="diagram-head">
          <div class="diagram-title">
            <span class="badge">RCA</span>
            <span>鱼骨图分析</span>
          </div>
          <div class="diagram-meta">共 {{ totalFactors }} 项因素</div>
        </div>

        <div class="diagram-wrap" :style="{ height: `${VIEW_H}px` }">
          <svg
            class="diagram"
            :viewBox="viewBox"
            :width="layout.width"
            :height="layout.height"
            preserveAspectRatio="xMidYMid meet"
            role="img"
            aria-label="鱼骨图"
          >
            <defs>
              <linearGradient :id="gid.spine" x1="0%" y1="0%" x2="100%" y2="0%">
                <stop offset="0%" stop-color="var(--color-primary-hover)" />
                <stop offset="55%" stop-color="var(--brand)" />
                <stop offset="100%" stop-color="var(--brand-strong)" />
              </linearGradient>
              <linearGradient :id="gid.head" x1="0%" y1="0%" x2="100%" y2="100%">
                <stop offset="0%" stop-color="var(--brand)" />
                <stop offset="100%" stop-color="var(--brand-strong)" />
              </linearGradient>
              <filter :id="gid.soft" x="-20%" y="-20%" width="140%" height="140%">
                <feDropShadow
                  dx="0"
                  dy="2"
                  stdDeviation="3"
                  flood-color="var(--brand-strong)"
                  flood-opacity="0.22"
                />
              </filter>
              <pattern :id="gid.dots" width="16" height="16" patternUnits="userSpaceOnUse">
                <circle
                  cx="1.5"
                  cy="1.5"
                  r="1"
                  fill="var(--mix-brand-45-color-border)"
                  opacity="0.55"
                />
              </pattern>
            </defs>

            <rect
              x="0"
              y="0"
              :width="layout.width"
              :height="layout.height"
              :fill="`url(#${gid.dots})`"
              opacity="0.45"
            />

            <path
              :d="`M ${tailX} ${spineY}
              C ${tailX - 4} ${spineY - 14}, ${tailX - 22} ${spineY - 38}, ${tailX - 36} ${spineY - 50}
              Q ${tailX - 18} ${spineY - 10}, ${tailX - 10} ${spineY}
              Q ${tailX - 18} ${spineY + 10}, ${tailX - 36} ${spineY + 50}
              C ${tailX - 22} ${spineY + 38}, ${tailX - 4} ${spineY + 14}, ${tailX} ${spineY}
              Z`"
              :fill="`url(#${gid.head})`"
              stroke="var(--brand-strong)"
              stroke-width="1"
              stroke-linejoin="round"
            />

            <rect
              :x="tailX"
              :y="spineY - 4"
              :width="headX - tailX + 2"
              height="8"
              rx="4"
              fill="var(--brand)"
            />
            <rect
              :x="tailX"
              :y="spineY - 4"
              :width="headX - tailX + 2"
              height="8"
              rx="4"
              :fill="`url(#${gid.spine})`"
            />

            <g :filter="`url(#${gid.soft})`">
              <path
                :d="`M ${headX} ${spineY - HEAD_HALF_H}
                Q ${headX - 14} ${spineY}, ${headX} ${spineY + HEAD_HALF_H}
                Q ${headX + HEAD_TIP * 0.72} ${spineY + HEAD_HALF_H * 0.78}, ${headX + HEAD_TIP} ${spineY}
                Q ${headX + HEAD_TIP * 0.72} ${spineY - HEAD_HALF_H * 0.78}, ${headX} ${spineY - HEAD_HALF_H}
                Z`"
                :fill="`url(#${gid.head})`"
                stroke="var(--brand-strong)"
                stroke-width="1"
                stroke-linejoin="round"
              />
              <text
                :x="headX + HEAD_TIP * 0.36"
                :y="spineY - 8"
                text-anchor="middle"
                class="problem-kicker"
              >
                结果 / 问题
              </text>
              <text
                :x="headX + HEAD_TIP * 0.36"
                :y="spineY + 14"
                text-anchor="middle"
                class="problem-text"
              >
                <title>{{ props.problemLabel }}</title>
                {{ problemText }}
              </text>
            </g>

            <g v-for="rib in ribs" :key="rib.key">
              <line
                :x1="rib.baseX"
                :y1="spineY"
                :x2="rib.tipX"
                :y2="rib.tipY"
                :stroke="rib.color"
                stroke-width="3.5"
                stroke-linecap="round"
                opacity="0.9"
              />
              <rect
                :x="rib.tipX - 36"
                :y="rib.side === 'top' ? rib.tipY - 34 : rib.tipY + 10"
                width="72"
                height="26"
                rx="13"
                :fill="rib.soft"
                :stroke="rib.color"
                stroke-width="1.5"
              />
              <text
                :x="rib.tipX"
                :y="rib.side === 'top' ? rib.tipY - 16 : rib.tipY + 28"
                text-anchor="middle"
                class="cat-label"
                :fill="rib.color"
              >
                {{ rib.label }} · {{ rib.total }}
              </text>
              <circle
                :cx="rib.baseX"
                :cy="spineY"
                r="4.5"
                fill="var(--brand)"
                stroke="var(--color-surface)"
                stroke-width="1.5"
              />
              <circle :cx="rib.tipX" :cy="rib.tipY" r="5" :fill="rib.color" />
              <text
                v-if="rib.more > 0"
                :x="rib.baseX - 8"
                :y="rib.side === 'top' ? spineY - 14 : spineY + 22"
                text-anchor="end"
                class="more-hint"
                :fill="rib.color"
              >
                +{{ rib.more }}
              </text>
            </g>

            <g
              v-for="m in causeMarks"
              :key="`${m.key}-${m.idx}`"
              class="cause-g"
              @click="onCauseClick(m)"
            >
              <line
                :x1="m.ax"
                :y1="m.ay"
                :x2="m.bx"
                :y2="m.by"
                :stroke="m.color"
                stroke-width="1.8"
                stroke-linecap="round"
              />
              <circle :cx="m.ax" :cy="m.ay" r="3" :fill="m.color" />
              <rect
                :x="m.pillX"
                :y="m.pillY"
                :width="m.pillW"
                :height="m.pillH"
                :rx="m.pillH / 2"
                :fill="m.soft"
                :stroke="m.color"
                stroke-width="1.2"
              />
              <title>{{ m.full }}{{ props.readonly ? '' : '（点击删除）' }}</title>
              <text :x="m.textX" :y="m.pillY" text-anchor="middle" class="cause-text" :fill="m.color">
                <tspan
                  v-for="(line, li) in m.lines"
                  :key="li"
                  :x="m.textX"
                  :dy="li === 0 ? m.lineH : m.lineH"
                >
                  {{ line }}
                </tspan>
              </text>
            </g>
          </svg>
        </div>
      </div>

      <AdverseFishboneCats
        :cat-views="catViews"
        :bone="bone"
        :drafts="drafts"
        :presets="props.presets"
        :readonly="props.readonly"
        :soft-of="softOf"
        :cat-css-vars="catCssVars"
        @remove="removeCause"
        @append="appendCause"
        @add="addCause"
      />
      <p v-if="!props.readonly" class="tip">点常见因素可直接挂上，也可手输。点图上胶囊可删除。</p>
    </template>
  </div>
</template>

<style scoped src="./AdverseFishbone.css"></style>
