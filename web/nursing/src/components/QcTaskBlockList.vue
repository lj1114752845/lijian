<script setup lang="ts">
import { NButton, NEmpty, NScrollbar } from 'naive-ui'
import {
  checkLineNeedsEvidence,
  type CheckItemPendingLine,
  type CheckPendingLine,
} from '../utils/qcCheckLines'
import { adverseLineNeedsEvidence, type AdversePendingLine } from '../utils/qcAdverseLines'
import {
  adverseBlockAllDone,
  adverseBlockHead,
  adverseBlockMeta,
  checkBlockAllDone,
  checkBlockHead,
  checkBlockKindLabel,
  checkBlockMeta,
  type QcTaskBlock,
} from '../utils/qcTaskBlocks'

defineProps<{
  shownBlocks: QcTaskBlock[]
  blocksLength: number
  hasMore: boolean
  completingKey: string | null
  viewCheckEvidence: (line: CheckItemPendingLine | CheckPendingLine) => void
  runCheckSelf: (line: CheckItemPendingLine) => void
  runCheck: (line: CheckPendingLine) => void
  viewAdverseEvidence: (line: AdversePendingLine) => void
  runAdverse: (line: AdversePendingLine) => void
}>()

const emit = defineEmits<{
  loadMore: []
}>()
</script>

<template>
        <div class="table-host">
          <NScrollbar class="list-scroll">
            <div v-if="!shownBlocks.length" class="empty">
              <NEmpty description="暂无质控待办" />
            </div>
            <div v-else class="sheet">
              <article
                v-for="block in shownBlocks"
                :key="block.key"
                class="combo"
                :class="{
                  'combo-adverse': block.kind === 'adverse',
                  'combo-check': block.kind === 'check',
                }"
              >
                <template v-if="block.kind === 'check'">
                  <header class="combo-head">
                    <div class="combo-head-main">
                      <div class="item-head">
                        <span class="kind-chip" data-kind="check">
                          {{ checkBlockKindLabel(block) }}
                        </span>
                        <span class="item-name">{{ checkBlockHead(block) }}</span>
                        <span v-if="checkBlockAllDone(block)" class="done-chip">已完成</span>
                      </div>
                      <div class="muted">{{ checkBlockMeta(block) }}</div>
                    </div>
                  </header>
                  <div
                    v-for="(group, gi) in block.groups"
                    :key="group.type === 'self' ? `self-${group.scoreId}` : `issue-${group.issueId}`"
                    class="measure-group"
                    :class="{
                      'measure-group-gap': gi > 0,
                      'is-returned': group.type === 'issue' && group.returned,
                    }"
                  >
                    <template v-if="group.type === 'self'">
                      <div class="measure-label muted">
                        自查 · {{ group.itemContent || '自查项' }}
                      </div>
                      <ul
                        class="combo-lines"
                        :class="{ 'is-combo': group.lines.length > 1 }"
                      >
                        <li
                          v-for="(line, i) in group.lines"
                          :key="line.key"
                          class="combo-line"
                          :class="{ 'is-done': line.done }"
                        >
                          <i
                            v-if="group.lines.length > 1"
                            class="brace"
                            :class="{ first: i === 0, last: i === group.lines.length - 1 }"
                          />
                          <div class="line-main">
                            <div class="line-title">
                              {{ line.title }}
                              <span v-if="line.done" class="done-chip">已完成</span>
                            </div>
                          </div>
                          <div class="line-act">
                            <NButton
                              v-if="line.done && line.kind === 'EVIDENCE'"
                              size="small"
                              quaternary
                              type="primary"
                              @click="viewCheckEvidence(line)"
                            >
                              查看
                            </NButton>
                            <NButton
                              v-else-if="!line.done"
                              size="small"
                              type="primary"
                              :loading="completingKey === line.key"
                              :disabled="completingKey != null && completingKey !== line.key"
                              @click="runCheckSelf(line)"
                            >
                              {{ checkLineNeedsEvidence(line) ? '填写' : '执行' }}
                            </NButton>
                          </div>
                        </li>
                      </ul>
                    </template>
                    <template v-else>
                      <div class="measure-label muted">
                        问题 · {{ group.description || '检查整改' }}
                        <span v-if="group.returned" class="return-chip">
                          被打回{{ group.returnLabel ? ` · ${group.returnLabel}` : '' }}
                        </span>
                      </div>
                      <div v-if="group.returned && group.returnReason" class="return-reason">
                        打回原因：{{ group.returnReason }}
                      </div>
                      <ul
                        class="combo-lines"
                        :class="{ 'is-combo': group.lines.length > 1 }"
                      >
                        <li
                          v-for="(line, i) in group.lines"
                          :key="line.key"
                          class="combo-line"
                          :class="{ 'is-done': line.done }"
                        >
                          <i
                            v-if="group.lines.length > 1"
                            class="brace"
                            :class="{ first: i === 0, last: i === group.lines.length - 1 }"
                          />
                          <div class="line-main">
                            <div class="line-title">
                              {{ line.title }}
                              <span v-if="line.done" class="done-chip">已完成</span>
                            </div>
                          </div>
                          <div class="line-act">
                            <NButton
                              v-if="line.done && line.kind === 'EVIDENCE'"
                              size="small"
                              quaternary
                              type="primary"
                              @click="viewCheckEvidence(line)"
                            >
                              查看
                            </NButton>
                            <NButton
                              v-else-if="!line.done"
                              size="small"
                              type="primary"
                              :loading="completingKey === line.key"
                              :disabled="completingKey != null && completingKey !== line.key"
                              @click="runCheck(line)"
                            >
                              {{ checkLineNeedsEvidence(line) ? '填写' : '执行' }}
                            </NButton>
                          </div>
                        </li>
                      </ul>
                    </template>
                  </div>
                </template>
                <template v-else>
                  <header class="combo-head">
                    <div class="combo-head-main">
                      <div class="item-head">
                        <span class="kind-chip" data-kind="adverse">不良事件</span>
                        <span class="item-name">{{ adverseBlockHead(block) }}</span>
                        <span v-if="adverseBlockAllDone(block)" class="done-chip">已完成</span>
                      </div>
                      <div class="muted">{{ adverseBlockMeta(block) }}</div>
                    </div>
                  </header>
                  <div
                    v-for="(measure, mi) in block.measures"
                    :key="measure.actionId"
                    class="measure-group"
                    :class="{
                      'measure-group-gap': mi > 0,
                      'is-returned': measure.returned,
                    }"
                  >
                    <div class="measure-label-row">
                      <div class="measure-label muted">
                        措施 · {{ measure.content || '整改措施' }}
                        <span v-if="measure.returned" class="return-chip">
                          被打回{{ measure.returnLabel ? ` · ${measure.returnLabel}` : '' }}
                        </span>
                      </div>
                    </div>
                    <div v-if="measure.returned && measure.returnReason" class="return-reason">
                      打回原因：{{ measure.returnReason }}
                    </div>
                    <ul
                      class="combo-lines"
                      :class="{ 'is-combo': measure.lines.length > 1 }"
                    >
                      <li
                        v-for="(line, i) in measure.lines"
                        :key="line.key"
                        class="combo-line"
                        :class="{ 'is-done': line.done }"
                      >
                        <i
                          v-if="measure.lines.length > 1"
                          class="brace"
                          :class="{ first: i === 0, last: i === measure.lines.length - 1 }"
                        />
                        <div class="line-main">
                          <div class="line-title">
                            {{ line.title }}
                            <span v-if="line.done" class="done-chip">已完成</span>
                          </div>
                        </div>
                        <div class="line-act">
                          <NButton
                            v-if="line.done && line.kind === 'EVIDENCE'"
                            size="small"
                            quaternary
                            type="primary"
                            @click="viewAdverseEvidence(line)"
                          >
                            查看
                          </NButton>
                          <NButton
                            v-else-if="!line.done"
                            size="small"
                            type="primary"
                            :loading="completingKey === line.key"
                            :disabled="completingKey != null && completingKey !== line.key"
                            @click="runAdverse(line)"
                          >
                            {{ adverseLineNeedsEvidence(line) ? '填写' : '执行' }}
                          </NButton>
                        </div>
                      </li>
                    </ul>
                  </div>
                </template>
              </article>
            </div>
          </NScrollbar>
          <div v-if="blocksLength > 0" class="list-more">
            <span class="list-more-meta">已显示 {{ shownBlocks.length }} / {{ blocksLength }}</span>
            <NButton v-if="hasMore" size="small" quaternary @click="emit('loadMore')">加载更多</NButton>
            <span v-else class="list-more-end">已全部加载</span>
          </div>
        </div>
</template>

<style scoped src="./QcTaskBlockList.css"></style>

