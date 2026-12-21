<script setup lang="ts">
import { inject, ref, watch } from 'vue'
import { DATA_PANEL_HOST_KEY, type DataPanelHost } from './host'
import { evalChartParse } from './evalParse'
import { mergePanelVars, resolveDataArgs } from './resolveArgs'
import type { DataPanelConfig } from './types'
import ChartHost from './ChartHost.vue'

const props = defineProps<{
  config?: DataPanelConfig | null
  /**
   * 外部参数（大屏 WardCode 等）+ toolbar 运行时值。
   * dataArgs 里 `@Name` 从此处取值（键大小写不敏感）。
   */
  vars?: Record<string, string> | null
  /** 仅 toolbar 值；与 vars 合并时 toolbar 覆盖同名键 */
  toolbarParams?: Record<string, string> | null
  /** 变化时静默重拉（实时刷新）；有旧图时不盖「加载中」 */
  reloadToken?: number | string | null
}>()

const host = inject<DataPanelHost | null>(DATA_PANEL_HOST_KEY, null)

const loading = ref(false)
const error = ref('')
const option = ref<Record<string, unknown> | null>(null)
let loadSeq = 0

async function load() {
  const cfg = props.config
  if (!cfg?.dataSource?.trim() || !cfg.parse?.trim()) {
    error.value = '未配置 dataSource / parse'
    option.value = null
    return
  }
  if (!host?.callProcedure) {
    error.value = '未注入 DataPanelHost.callProcedure'
    option.value = null
    return
  }
  const seq = ++loadSeq
  const showSpinner = option.value == null
  if (showSpinner) loading.value = true
  error.value = ''
  try {
    const merged = mergePanelVars(props.vars, props.toolbarParams)
    const args = resolveDataArgs(cfg.dataArgs, merged)
    const rows = await host.callProcedure(cfg.dataSource.trim(), args)
    if (seq !== loadSeq) return
    option.value = await evalChartParse(cfg.parse, { rows, args })
  } catch (e) {
    if (seq !== loadSeq) return
    error.value = e instanceof Error ? e.message : '加载失败'
    option.value = null
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

watch(
  () =>
    props.config
      ? [
          props.config.dataSource,
          props.config.dataArgs,
          props.config.parse,
          JSON.stringify(props.vars ?? {}),
          JSON.stringify(props.toolbarParams ?? {}),
          props.reloadToken ?? 0,
        ]
      : null,
  () => void load(),
  { immediate: true },
)
</script>

<template>
  <div class="dp-chart-wrap">
    <div v-if="loading" class="dp-hint">加载中…</div>
    <div v-else-if="error" class="dp-hint dp-err">{{ error }}</div>
    <ChartHost v-else-if="option" :option="option" />
    <div v-else class="dp-hint">暂无数据</div>
  </div>
</template>

<style scoped>
.dp-chart-wrap {
  width: 100%;
  height: 100%;
  min-height: 120px;
}
.dp-hint {
  padding: 12px;
  font-size: 13px;
  color: var(--n-text-color-3, #94a3b8);
}
.dp-err {
  color: var(--n-error-color, #e03131);
}
</style>
