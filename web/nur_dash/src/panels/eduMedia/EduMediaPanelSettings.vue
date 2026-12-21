<script setup lang="ts">
import {
  NButton,
  NCheckbox,
  NInputNumber,
  NSelect,
  NSpace,
  NSpin,
  NSwitch,
  NText,
  useMessage,
} from 'naive-ui'
import { computed, onMounted, ref } from 'vue'
import { ApiError } from '../../api/http'
import {
  listUploadResources,
  UPLOAD_CATEGORY_DASH_EDU,
  type UploadResourceVo,
} from '../../api/upload'
import type { EduMediaFit, EduMediaItem, EduMediaPanelConfig } from './types'

const props = defineProps<{
  config: EduMediaPanelConfig
}>()

const emit = defineEmits<{
  'update:config': [config: EduMediaPanelConfig]
}>()

const message = useMessage()
const loading = ref(false)
const catalog = ref<UploadResourceVo[]>([])

const fitOptions = [
  { label: '完整显示 contain', value: 'contain' },
  { label: '铺满裁切 cover', value: 'cover' },
]

const selectedIds = computed(() => new Set(props.config.items.map((x) => x.resourceId)))

function patch(partial: Partial<EduMediaPanelConfig>) {
  emit('update:config', { ...props.config, ...partial })
}

async function loadCatalog() {
  loading.value = true
  try {
    catalog.value = await listUploadResources(UPLOAD_CATEGORY_DASH_EDU)
  } catch (e) {
    catalog.value = []
    message.error(e instanceof ApiError ? e.message : '加载宣教资源失败')
  } finally {
    loading.value = false
  }
}

function toItem(vo: UploadResourceVo): EduMediaItem {
  return {
    resourceId: vo.id,
    url: vo.url,
    contentType: vo.contentType,
    fileName: vo.fileName,
  }
}

function toggleResource(vo: UploadResourceVo, checked: boolean) {
  if (checked) {
    if (selectedIds.value.has(vo.id)) return
    patch({ items: [...props.config.items, toItem(vo)] })
    return
  }
  patch({ items: props.config.items.filter((x) => x.resourceId !== vo.id) })
}

function move(idx: number, delta: number) {
  const next = [...props.config.items]
  const j = idx + delta
  if (j < 0 || j >= next.length) return
  const tmp = next[idx]!
  next[idx] = next[j]!
  next[j] = tmp
  patch({ items: next })
}

function removeAt(idx: number) {
  patch({ items: props.config.items.filter((_, i) => i !== idx) })
}

function onFit(v: string) {
  patch({ fit: (v === 'cover' ? 'cover' : 'contain') as EduMediaFit })
}

function onInterval(v: number | null) {
  const n = typeof v === 'number' && Number.isFinite(v) ? Math.max(2, Math.min(3600, Math.round(v))) : 8
  patch({ intervalSec: n })
}

function kindLabel(ct: string, fileName?: string): string {
  const t = (ct ?? '').toLowerCase()
  if (t.startsWith('video/')) return '视频'
  const n = (fileName ?? '').toLowerCase()
  if (/\.(mp4|webm|ogg)(\?|#|$)/.test(n)) return '视频'
  return '图片'
}

onMounted(() => {
  void loadCatalog()
})
</script>

<template>
  <NSpace vertical :size="10">
    <div class="field">
      <NText depth="3" style="font-size: 12px">轮播间隔（秒，仅图片）</NText>
      <NInputNumber
        size="small"
        :value="config.intervalSec"
        :min="2"
        :max="3600"
        style="width: 100%"
        @update:value="onInterval"
      />
      <NText depth="3" style="font-size: 12px">视频播完立即切下一张，不等待此间隔</NText>
    </div>
    <div class="field">
      <NText depth="3" style="font-size: 12px">适应方式</NText>
      <NSelect size="small" :value="config.fit" :options="fitOptions" @update:value="onFit" />
    </div>
    <div class="field">
      <div class="switch-row">
        <NText depth="3" style="font-size: 12px">静音播放</NText>
        <NSwitch
          size="small"
          :value="config.muted === true"
          @update:value="(v) => patch({ muted: v })"
        />
      </div>
      <NText depth="3" style="font-size: 12px">默认关闭（有声）；开启后视频始终静音</NText>
    </div>

    <div class="field">
      <NSpace align="center" justify="space-between">
        <NText depth="3" style="font-size: 12px">选用宣教素材</NText>
        <NButton size="tiny" quaternary :loading="loading" @click="loadCatalog">刷新列表</NButton>
      </NSpace>
      <NSpin :show="loading" size="small">
        <div v-if="catalog.length" class="catalog">
          <label v-for="vo in catalog" :key="vo.id" class="catalog-row">
            <NCheckbox
              :checked="selectedIds.has(vo.id)"
              @update:checked="(v) => toggleResource(vo, v)"
            />
            <div class="meta">
              <NText style="font-size: 12px">{{ vo.fileName }}</NText>
              <NText depth="3" style="font-size: 12px">{{ kindLabel(vo.contentType, vo.fileName) }}</NText>
            </div>
          </label>
        </div>
        <NText v-else depth="3" style="font-size: 12px">
          暂无资源，请到护理端「资源管理 → 宣教资源」上传
        </NText>
      </NSpin>
    </div>

    <div v-if="config.items.length" class="field">
      <NText depth="3" style="font-size: 12px">已选顺序（轮播）</NText>
      <div class="list">
        <div v-for="(it, idx) in config.items" :key="it.resourceId" class="row">
          <div class="meta">
            <NText style="font-size: 12px">{{ it.fileName || it.resourceId }}</NText>
            <NText depth="3" style="font-size: 12px">{{ kindLabel(it.contentType, it.fileName) }}</NText>
          </div>
          <NButton size="tiny" quaternary :disabled="idx === 0" @click="move(idx, -1)">上</NButton>
          <NButton
            size="tiny"
            quaternary
            :disabled="idx === config.items.length - 1"
            @click="move(idx, 1)"
          >
            下
          </NButton>
          <NButton size="tiny" quaternary type="error" @click="removeAt(idx)">移除</NButton>
        </div>
      </div>
    </div>
  </NSpace>
</template>

<style scoped>
.field {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.switch-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.catalog,
.list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 180px;
  overflow: auto;
}
.catalog-row,
.row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 0;
  border-bottom: 1px solid rgba(128, 128, 128, 0.2);
}
.catalog-row {
  cursor: pointer;
}
.meta {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.meta :deep(.n-text) {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
