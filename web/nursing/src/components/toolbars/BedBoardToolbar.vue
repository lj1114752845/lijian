<script setup lang="ts">
import { computed, watch } from 'vue'
import { NButton, NButtonGroup, NDatePicker, NIcon, NInput, NSelect } from 'naive-ui'
import { GridOutline, ListOutline, SearchOutline } from '@vicons/ionicons5'
import { defaultDischargedRange, injectBoardFilters } from '../../composables/useBoardFilters'
import { injectViewport } from '../../composables/useViewport'

const { stayStatus, dischargedRange, keyword, viewMode } = injectBoardFilters()
const { controlSize } = injectViewport()

const stayOptions = [
  { label: '在院', value: 'in' },
  { label: '近期出院', value: 'recent_out' },
]

const showOutRange = computed(() => stayStatus.value === 'recent_out')

watch(
  stayStatus,
  (v) => {
    if (v === 'recent_out' && (!dischargedRange.value || dischargedRange.value.length !== 2)) {
      dischargedRange.value = defaultDischargedRange()
    }
  },
  { immediate: true },
)
</script>

<template>
  <div class="toolbar">
    <NButtonGroup :size="controlSize">
      <NButton
        :type="viewMode === 'grid' ? 'primary' : 'default'"
        secondary
        title="床位卡"
        @click="viewMode = 'grid'"
      >
        <template #icon>
          <NIcon :component="GridOutline" />
        </template>
      </NButton>
      <NButton
        :type="viewMode === 'list' ? 'primary' : 'default'"
        secondary
        title="列表"
        @click="viewMode = 'list'"
      >
        <template #icon>
          <NIcon :component="ListOutline" />
        </template>
      </NButton>
    </NButtonGroup>

    <NSelect
      v-model:value="stayStatus"
      :size="controlSize"
      :options="stayOptions"
      class="filter"
    />
    <NDatePicker
      v-if="showOutRange"
      v-model:value="dischargedRange"
      type="daterange"
      clearable
      :size="controlSize"
      class="range"
      start-placeholder="出院起"
      end-placeholder="出院止"
    />
    <NInput
      v-model:value="keyword"
      :size="controlSize"
      clearable
      placeholder="搜索患者诊疗号、床位号或姓名"
      class="search"
    >
      <template #prefix>
        <NIcon :component="SearchOutline" />
      </template>
    </NInput>
  </div>
</template>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  gap: var(--header-gap);
  min-width: 0;
}

.filter {
  width: var(--filter-w);
  flex-shrink: 0;
}

.range {
  width: 260px;
  flex-shrink: 0;
}

.search {
  width: var(--search-w);
  max-width: 100%;
}
</style>
