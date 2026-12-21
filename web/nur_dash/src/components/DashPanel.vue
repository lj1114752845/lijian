<script setup lang="ts">
import { computed } from 'vue'
import { measureCells, rectToStyle } from '../grid/math'
import { useDashStore } from '../composables/useDashStore'
import type { DashMode, DashPanel } from '../model/types'
import type { BasePanelConfig } from '../panels/baseConfig'
import DataPanelBody from '../panels/dataPanel/DataPanelBody.vue'
import type { DashDataPanelConfig } from '../panels/dataPanel/types'
import { getPanelDef } from '../panels/definition'

const props = defineProps<{
  panel: DashPanel
  mode: DashMode
  selected: boolean
  cols: number
  rows: number
  margin: [number, number]
  containerWidth: number
  containerHeight: number
}>()

const emit = defineEmits<{
  select: [id: string]
}>()

const store = useDashStore()

const def = computed(() => getPanelDef(props.panel.type))

const style = computed(() => {
  if (props.containerWidth <= 0 || props.containerHeight <= 0) {
    return { display: 'none' }
  }
  const m = measureCells(
    props.containerWidth,
    props.containerHeight,
    props.cols,
    props.rows,
    props.margin,
  )
  return rectToStyle(props.panel, m)
})

function onSelect() {
  if (props.mode === 'edit') emit('select', props.panel.id)
}

/** 自定义 Body 回写配置字段（如 richText html） */
function onBodyPatch(partial: Record<string, unknown>) {
  store.updatePanelConfig(props.panel.id, partial)
}
</script>

<template>
  <div
    class="dash-panel"
    :class="{
      'is-edit': mode === 'edit',
      'is-selected': selected,
    }"
    :data-id="panel.id"
    :data-editable="mode === 'edit' ? 'true' : 'false'"
    :data-gx="panel.x"
    :data-gy="panel.y"
    :data-gw="panel.w"
    :data-gh="panel.h"
    data-x="0"
    data-y="0"
    :style="style"
    @click.stop="onSelect"
  >
    <header v-if="panel.config.showHeader" class="dash-panel__header">
      <span class="dash-panel__title">{{ panel.config.title }}</span>
    </header>
    <div class="dash-panel__body">
      <DataPanelBody
        v-if="def?.dataPanelKind"
        :kind="def.dataPanelKind"
        :config="(panel.config as unknown as DashDataPanelConfig)"
      />
      <component
        :is="def.Body"
        v-else-if="def?.Body"
        :config="panel.config"
        :interactive="mode === 'view' && !!def.bodyInteractiveInView"
        @update:html="(html: string) => onBodyPatch({ html })"
        @update:config="(c: BasePanelConfig) => store.setPanelConfig(panel.id, c)"
      />
      <span v-else class="dash-panel__placeholder">未注册面板：{{ panel.type }}</span>
    </div>

    <template v-if="mode === 'edit'">
      <i class="dash-panel__resize dash-panel__resize--n" />
      <i class="dash-panel__resize dash-panel__resize--s" />
      <i class="dash-panel__resize dash-panel__resize--e" />
      <i class="dash-panel__resize dash-panel__resize--w" />
      <i class="dash-panel__resize dash-panel__resize--ne" />
      <i class="dash-panel__resize dash-panel__resize--nw" />
      <i class="dash-panel__resize dash-panel__resize--se" />
      <i class="dash-panel__resize dash-panel__resize--sw" />
    </template>
  </div>
</template>

<style scoped>
.dash-panel {
  position: absolute;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  border-radius: 6px;
  background: var(--panel-bg);
  border: 1px solid var(--panel-border);
  overflow: visible;
  touch-action: none;
  user-select: none;
}

.dash-panel.is-edit {
  cursor: grab;
}

.dash-panel.is-edit:active {
  cursor: grabbing;
}

.dash-panel.is-selected {
  border-color: var(--accent);
  box-shadow: 0 0 0 1px var(--accent);
  z-index: 5;
}

.dash-panel__header {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  min-height: 28px;
  padding: 0 10px;
  background: var(--panel-header-bg);
  border-bottom: 1px solid var(--panel-border);
  border-radius: 6px 6px 0 0;
}

.dash-panel__title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-h);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.dash-panel__body {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: var(--panel-body-bg);
  border-radius: 0 0 6px 6px;
  overflow: hidden;
}

.dash-panel.is-edit .dash-panel__body > * {
  pointer-events: none;
  user-select: none;
}

.dash-panel__placeholder {
  margin: auto;
  font-size: 12px;
  color: var(--text-muted);
  letter-spacing: 0.04em;
  pointer-events: none;
}

.dash-panel__resize {
  position: absolute;
  z-index: 5;
  background: var(--accent);
  opacity: 0;
}

.dash-panel.is-selected .dash-panel__resize,
.dash-panel.is-edit:hover .dash-panel__resize {
  opacity: 0.9;
}

.dash-panel__resize--n,
.dash-panel__resize--s {
  left: 18%;
  right: 18%;
  height: 6px;
  cursor: ns-resize;
}

.dash-panel__resize--e,
.dash-panel__resize--w {
  top: 18%;
  bottom: 18%;
  width: 6px;
  cursor: ew-resize;
}

.dash-panel__resize--n {
  top: -3px;
}
.dash-panel__resize--s {
  bottom: -3px;
}
.dash-panel__resize--e {
  right: -3px;
}
.dash-panel__resize--w {
  left: -3px;
}

.dash-panel__resize--ne,
.dash-panel__resize--nw,
.dash-panel__resize--se,
.dash-panel__resize--sw {
  width: 10px;
  height: 10px;
  border-radius: 2px;
}

.dash-panel__resize--ne {
  top: -4px;
  right: -4px;
  cursor: nesw-resize;
}
.dash-panel__resize--nw {
  top: -4px;
  left: -4px;
  cursor: nwse-resize;
}
.dash-panel__resize--se {
  bottom: -4px;
  right: -4px;
  cursor: nwse-resize;
}
.dash-panel__resize--sw {
  bottom: -4px;
  left: -4px;
  cursor: nesw-resize;
}
</style>
