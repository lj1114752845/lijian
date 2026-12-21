<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import {
  ChartPanel,
  mergeToolbarParams,
  PanelToolbar,
  TablePanel,
} from '@lijian/data-panel'
import { useDashVars } from '../../composables/useDashVars'
import { usePanelAutoCycle } from '../../composables/usePanelAutoCycle'
import type { DashDataPanelConfig } from './types'

const props = defineProps<{
  config: DashDataPanelConfig
  kind: 'chart' | 'table'
}>()

const { map: dashVars } = useDashVars()

// 09-H2：表格/图表接自动刷新——库 TablePanel/ChartPanel 已支持 reloadToken，
// 这里用 usePanelAutoCycle 按面板/全局刷新秒数递增 token 触发重拉（无滚动容器，不接自动滚动）。
const reloadToken = ref(0)
usePanelAutoCycle({
  panelScrollSec: computed(() => props.config.autoScrollIntervalSec),
  panelRefreshSec: computed(() => props.config.autoRefreshIntervalSec),
  onRefresh: () => {
    reloadToken.value += 1
  },
})

const toolbarParams = reactive<Record<string, string>>({})

watch(
  () => props.config.toolbar,
  (tb) => {
    const next = mergeToolbarParams(tb ?? [], toolbarParams)
    for (const k of Object.keys(toolbarParams)) {
      if (!(k in next)) delete toolbarParams[k]
    }
    Object.assign(toolbarParams, next)
  },
  { immediate: true, deep: true },
)

const panelConfig = computed(() => ({
  dataSource: props.config.dataSource,
  dataArgs: props.config.dataArgs,
  parse: props.config.parse,
  toolbar: props.config.toolbar,
  style: props.config.style,
}))

const hasToolbar = computed(() => (props.config.toolbar?.length ?? 0) > 0)
</script>

<template>
  <div class="dp-body">
    <div v-if="hasToolbar" class="dp-body__tb">
      <PanelToolbar
        :controls="config.toolbar!"
        :model-value="toolbarParams"
        @update:model-value="(v) => Object.assign(toolbarParams, v)"
      />
    </div>
    <div class="dp-body__main">
      <ChartPanel
        v-if="kind === 'chart'"
        :config="panelConfig"
        :vars="dashVars"
        :toolbar-params="toolbarParams"
        :reload-token="reloadToken"
      />
      <TablePanel
        v-else
        :config="panelConfig"
        :vars="dashVars"
        :toolbar-params="toolbarParams"
        :reload-token="reloadToken"
      />
    </div>
  </div>
</template>

<style scoped>
.dp-body {
  width: 100%;
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.dp-body__tb {
  flex: 0 0 auto;
  padding: 4px 8px 0;
  display: flex;
  justify-content: flex-end;
}
.dp-body__main {
  flex: 1 1 auto;
  min-height: 0;
  height: 0; /* 与 flex:1 配合，给 TablePanel 明确高度供 Naive flex-height */
  display: flex;
  flex-direction: column;
}
.dp-body__main > * {
  flex: 1 1 auto;
  min-height: 0;
  min-width: 0;
}
</style>
