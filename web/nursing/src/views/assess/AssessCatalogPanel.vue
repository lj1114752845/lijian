<script setup lang="ts">
/**
 * 护评文书左栏（业务：选哪份文书来填 / 看历史评估）。
 * 目录树与评估历史两个 Tab 都在这里；数据与动作由页面通过 ctx 提供。
 */
import {
  NCollapse,
  NCollapseItem,
  NEmpty,
  NIcon,
  NInput,
  NScrollbar,
  NSpin,
  NTag,
} from 'naive-ui'
import { FolderOutline, SearchOutline, TrashOutline } from '@vicons/ionicons5'
import { formatDateTime } from '../../utils/format'
import NurseLoading from '../../components/NurseLoading.vue'
import type { AssessCatalogCtx } from './types'

const props = defineProps<{ ctx: AssessCatalogCtx }>()

const {
  cureNo,
  treeLoading,
  expandedCats,
  catalogKeyword,
  filteredCatalogGroups,
  leftTab,
  historyLoading,
  historySelectedId,
  historyKeyword,
  filteredHistoryList,
  draftCount,
  startNew,
  setLeftTab,
  confirmDeleteDraft,
  openHistoryRow,
} = props.ctx
</script>

<template>
    <aside class="tree-pane">
      <div class="side-tabs" role="tablist">
        <button
          type="button"
          role="tab"
          class="side-tab"
          :class="{ active: leftTab === 'catalog' }"
          :aria-selected="leftTab === 'catalog'"
          @click="setLeftTab('catalog')"
        >
          文书目录
        </button>
        <button
          type="button"
          role="tab"
          class="side-tab"
          :class="{ active: leftTab === 'history' }"
          :aria-selected="leftTab === 'history'"
          :disabled="!cureNo"
          @click="setLeftTab('history')"
        >
          评估历史
          <span v-if="draftCount > 0" class="side-tab-badge">{{ draftCount > 99 ? '99+' : draftCount }}</span>
        </button>
      </div>

      <NSpin v-if="leftTab === 'catalog'" :show="treeLoading" class="tree-spin" :rotate="false" :size="72">
          <template #icon><NurseLoading :size="72" text="" bare /></template>
          <template #description>加载中…</template>
        <div class="catalog-search">
          <NInput
            v-model:value="catalogKeyword"
            clearable
            size="medium"
            placeholder="搜索文书名称"
          >
            <template #prefix>
              <NIcon :component="SearchOutline" :size="16" />
            </template>
          </NInput>
        </div>
        <NScrollbar class="tree-scroll">
          <NCollapse
            v-if="filteredCatalogGroups.length"
            v-model:expanded-names="expandedCats"
            arrow-placement="right"
            display-directive="show"
            class="catalog-collapse"
          >
            <NCollapseItem
              v-for="group in filteredCatalogGroups"
              :key="group.key"
              :name="group.key"
            >
              <template #header>
                <div class="cat-header">
                  <NIcon :component="FolderOutline" :size="20" class="cat-folder" />
                  <span class="cat-name">{{ group.name }}</span>
                </div>
              </template>
              <div class="sheet-list">
                <div
                  v-for="sheet in group.sheets"
                  :key="sheet.code"
                  class="sheet-row"
                >
                  <span class="sheet-name" :title="sheet.name">{{ sheet.name }}</span>
                  <button
                    type="button"
                    class="sheet-add-btn"
                    title="新建填写"
                    @click="startNew(sheet.code)"
                  >
                    +
                  </button>
                </div>
              </div>
            </NCollapseItem>
          </NCollapse>
          <div v-else-if="!treeLoading" class="pane-empty">
            <NEmpty :description="catalogKeyword.trim() ? '未找到匹配文书' : '暂无启用文书'" />
          </div>
        </NScrollbar>
      </NSpin>

      <NSpin v-else :show="historyLoading" class="tree-spin" :rotate="false" :size="72">
          <template #icon><NurseLoading :size="72" text="" bare /></template>
          <template #description>加载中…</template>
        <div class="catalog-search">
          <NInput
            v-model:value="historyKeyword"
            clearable
            size="medium"
            placeholder="搜索文书名称/编码/记录人"
          >
            <template #prefix>
              <NIcon :component="SearchOutline" :size="16" />
            </template>
          </NInput>
        </div>
        <NScrollbar class="tree-scroll">
          <div
            v-for="row in filteredHistoryList"
            :key="row.id"
            class="history-item"
            :class="{ active: historySelectedId === row.id }"
            @click="openHistoryRow(row)"
          >
            <div class="history-name">
              <span class="history-name-text" :title="row.sheetName || row.sheetCode">{{ row.sheetName || row.sheetCode }}</span>
              <button
                v-if="row.status === 1"
                type="button"
                class="history-del-btn"
                title="删除草稿"
                @click.stop="confirmDeleteDraft(row)"
              >
                <NIcon :component="TrashOutline" :size="14" />
              </button>
            </div>
            <div class="history-meta">
              <NTag size="tiny" :type="row.status === 2 ? 'success' : 'warning'" :bordered="false">
                {{ row.status === 2 ? '已归档' : '草稿' }}
              </NTag>
              <span>{{ formatDateTime(row.updateTime || row.createTime) }}</span>
            </div>
            <div class="history-sub">
              {{ row.createName || '' }}
              {{ row.status === 2 ? ' · 只读预览' : ' · 可继续填写' }}
            </div>
          </div>
          <div v-if="!historyLoading && !filteredHistoryList.length" class="pane-empty">
            <NEmpty :description="historyKeyword.trim() ? '未找到匹配记录' : '暂无评估历史'" />
          </div>
        </NScrollbar>
      </NSpin>
    </aside>
</template>

<style scoped src="./AssessCatalogPanel.css"></style>
