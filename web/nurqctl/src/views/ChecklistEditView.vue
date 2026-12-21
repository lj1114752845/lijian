<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import {
  NButton,
  NCheckbox,
  NCheckboxGroup,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NSelect,
  NSpace,
  NSpin,
  NTag,
  useMessage,
} from 'naive-ui'
import {
  CHECKLIST_MODE_OPTIONS,
  ITEM_ROLE_OPTIONS,
  createChecklist,
  getChecklist,
  updateChecklist,
  type CheckEvidenceReqItem,
} from '../api/check'
import { ApiError } from '../api/http'

const props = defineProps<{
  /** null = 新建；数字 = 编辑已有 */
  checklistId: number | null
}>()

const emit = defineEmits<{
  saved: [id: number]
  cancel: []
}>()

const message = useMessage()

const loading = ref(false)
const saving = ref(false)
const isNew = computed(() => props.checklistId == null)
const editingId = ref<number | null>(null)

const EVIDENCE_PART_OPTIONS = [
  { label: '说明', value: 'note' },
  { label: '拍照', value: 'photo' },
  { label: '视频', value: 'video' },
  { label: '附件', value: 'file' },
]

type EvidenceDraft = {
  key: string
  name: string
  parts: string[]
  label: string
}

type ItemDraft = {
  id: number | null
  content: string
  itemRole: string
  maxScore: number
  required: boolean
  evidence: EvidenceDraft[]
  pendingName: string
  pendingParts: string[]
  sortOrder: number
}

const form = reactive({
  code: '',
  name: '',
  mode: 'INSPECT',
  standardRef: '',
  description: '',
  enabled: true,
})
const items = ref<ItemDraft[]>([])
const isMixed = computed(() => form.mode === 'MIXED')

/** 新建时生成编码：CL_ + 时间戳 + 短随机，落库前会再转大写。 */
function genChecklistCode() {
  const now = new Date()
  const pad = (n: number, w = 2) => String(n).padStart(w, '0')
  const stamp =
    `${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}` +
    `${pad(now.getHours())}${pad(now.getMinutes())}${pad(now.getSeconds())}`
  const rand = Math.random().toString(36).slice(2, 6).toUpperCase()
  form.code = `CL_${stamp}_${rand}`.slice(0, 32)
}

function emptyItem(sortOrder: number): ItemDraft {
  return {
    id: null,
    content: '',
    itemRole: form.mode === 'SELF' ? 'SELF' : 'INSPECT',
    maxScore: 1,
    required: true,
    evidence: [],
    pendingName: '',
    pendingParts: ['note', 'photo'],
    sortOrder,
  }
}

function reqsFromEvidence(list: EvidenceDraft[]): CheckEvidenceReqItem[] {
  return list.map((e) => {
    const parts = new Set(e.parts)
    return {
      name: e.name.trim() || '现场证据',
      requireNote: parts.has('note'),
      requirePhoto: parts.has('photo'),
      requireVideo: parts.has('video'),
      requireFile: parts.has('file'),
    }
  })
}

function evidenceFromReqs(reqs?: CheckEvidenceReqItem[] | null): EvidenceDraft[] {
  if (!reqs?.length) return []
  return reqs.map((r, idx) => {
    const parts: string[] = []
    if (r.requireNote) parts.push('note')
    if (r.requirePhoto) parts.push('photo')
    if (r.requireVideo) parts.push('video')
    if (r.requireFile) parts.push('file')
    if (!parts.length) parts.push('note', 'photo')
    const name = (r.name || '').trim() || '现场证据'
    const labels = EVIDENCE_PART_OPTIONS.filter((p) => parts.includes(p.value)).map((p) => p.label)
    return {
      key: `e-${idx}`,
      name,
      parts,
      label: `${name}（${labels.join('、')}）`,
    }
  })
}

function resetNew() {
  form.code = ''
  form.name = ''
  form.mode = 'INSPECT'
  form.standardRef = ''
  form.description = ''
  form.enabled = true
  items.value = [emptyItem(10)]
  editingId.value = null
  genChecklistCode()
}

watch(
  () => form.mode,
  (mode) => {
    if (mode === 'MIXED') return
    const role = mode === 'SELF' ? 'SELF' : 'INSPECT'
    for (const it of items.value) it.itemRole = role
  },
)

async function load() {
  if (props.checklistId == null) {
    resetNew()
    return
  }
  loading.value = true
  try {
    const row = await getChecklist(props.checklistId)
    editingId.value = row.id
    form.code = row.code
    form.name = row.name
    form.mode = row.mode || 'INSPECT'
    form.standardRef = row.standardRef || ''
    form.description = row.description || ''
    form.enabled = row.enabled
    items.value = (row.items || []).map((it) => ({
      id: it.id,
      content: it.content,
      itemRole: it.itemRole || (row.mode === 'SELF' ? 'SELF' : 'INSPECT'),
      maxScore: it.maxScore,
      required: it.required,
      evidence: evidenceFromReqs(it.evidenceReqs),
      pendingName: '',
      pendingParts: ['note', 'photo'],
      sortOrder: it.sortOrder,
    }))
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载失败')
    emit('cancel')
  } finally {
    loading.value = false
  }
}

watch(
  () => props.checklistId,
  () => void load(),
  { immediate: true },
)

function addItem() {
  const next = (items.value.length + 1) * 10
  items.value.push(emptyItem(next))
}

function removeItem(idx: number) {
  if (items.value.length <= 1) {
    message.warning('至少保留一条条目')
    return
  }
  items.value.splice(idx, 1)
}

function addEvidence(it: ItemDraft) {
  if (it.evidence.length >= 5) {
    message.warning('一条最多 5 份证据要求')
    return
  }
  if (!it.pendingParts.length) {
    message.warning('证据至少勾选一项')
    return
  }
  const name = it.pendingName.trim() || '现场证据'
  const labels = EVIDENCE_PART_OPTIONS.filter((p) => it.pendingParts.includes(p.value)).map(
    (p) => p.label,
  )
  it.evidence.push({
    key: `e-${Date.now()}`,
    name,
    parts: [...it.pendingParts],
    label: `${name}（${labels.join('、')}）`,
  })
  it.pendingName = ''
  it.pendingParts = ['note', 'photo']
}

function removeEvidence(it: ItemDraft, key: string) {
  it.evidence = it.evidence.filter((e) => e.key !== key)
}

async function onSave() {
  if (!form.code.trim() || !form.name.trim()) {
    message.warning('请填写编码与名称')
    return
  }
  if (form.mode === 'MIXED') {
    const roles = new Set(items.value.map((it) => it.itemRole))
    if (!roles.has('INSPECT') || !roles.has('SELF')) {
      message.warning('「检查与自查」须同时包含检查项与自查项')
      return
    }
  }
  const cleaned = items.value
    .map((it, idx) => ({
      id: it.id,
      content: it.content.trim(),
      itemRole: form.mode === 'MIXED' ? it.itemRole : form.mode === 'SELF' ? 'SELF' : 'INSPECT',
      maxScore: it.maxScore || 1,
      required: it.required,
      evidenceReqs: reqsFromEvidence(it.evidence),
      sortOrder: it.sortOrder || (idx + 1) * 10,
    }))
    .filter((it) => it.content)
  if (!cleaned.length) {
    message.warning('请至少填写一条检查条目')
    return
  }
  for (const it of cleaned) {
    if (!it.evidenceReqs.length) continue
    const ok = it.evidenceReqs.some(
      (r) => r.requireNote || r.requirePhoto || r.requireVideo || r.requireFile,
    )
    if (!ok) {
      message.warning(`条目「${it.content}」已加证据时至少勾选一项`)
      return
    }
  }
  const body = {
    code: form.code.trim(),
    name: form.name.trim(),
    mode: form.mode,
    standardRef: form.standardRef.trim() || null,
    description: form.description.trim() || null,
    enabled: form.enabled,
    items: cleaned,
  }
  saving.value = true
  try {
    if (isNew.value) {
      const newId = await createChecklist(body)
      message.success('检查表已创建')
      emit('saved', newId)
    } else {
      const id = editingId.value ?? props.checklistId!
      await updateChecklist(id, body)
      message.success('检查表已保存')
      emit('saved', id)
    }
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <NSpin :show="loading">
    <div class="edit-body">
      <NForm label-placement="left" label-width="88" require-mark-placement="right">
        <NFormItem label="编码" required>
          <NSpace align="center" :wrap="false">
            <NInput
              v-model:value="form.code"
              :disabled="!isNew"
              maxlength="32"
              placeholder="如 CL_WARD_WEEK"
              style="width: 240px"
            />
            <NButton v-if="isNew" secondary size="small" @click="genChecklistCode">
              自动生成
            </NButton>
          </NSpace>
        </NFormItem>
        <NFormItem label="名称" required>
          <NInput v-model:value="form.name" maxlength="200" />
        </NFormItem>
        <NFormItem label="模式" required>
          <NSelect
            v-model:value="form.mode"
            :options="CHECKLIST_MODE_OPTIONS"
            style="width: 200px"
          />
        </NFormItem>
        <NFormItem label="标准锚点">
          <NInput
            v-model:value="form.standardRef"
            maxlength="200"
            placeholder="如 WS/T 313—2019"
          />
        </NFormItem>
        <NFormItem label="说明">
          <NInput v-model:value="form.description" type="textarea" :rows="2" maxlength="1000" />
        </NFormItem>
        <NFormItem label="启用">
          <NCheckbox v-model:checked="form.enabled">启用此检查表</NCheckbox>
        </NFormItem>
      </NForm>

      <div class="items-head">
        <h2>检查条目 <span class="req">*</span></h2>
        <NButton size="small" @click="addItem">添加条目</NButton>
      </div>
      <div v-for="(it, idx) in items" :key="idx" class="item-block">
        <div class="item-row">
          <div class="item-field item-field-grow">
            <div class="item-field-label"><span class="req">*</span>条目内容</div>
            <NInput v-model:value="it.content" placeholder="填写检查条目" />
          </div>
          <div v-if="isMixed" class="item-field" style="width: 110px">
            <div class="item-field-label"><span class="req">*</span>角色</div>
            <NSelect v-model:value="it.itemRole" :options="ITEM_ROLE_OPTIONS" />
          </div>
          <div class="item-field">
            <div class="item-field-label"><span class="req">*</span>满分</div>
            <label class="item-score">
              <NInputNumber
                v-model:value="it.maxScore"
                :min="0"
                :max="100"
                :show-button="false"
                style="width: 72px"
              />
              <span class="item-score__unit">分</span>
            </label>
          </div>
          <NCheckbox v-model:checked="it.required" style="align-self: center">必检</NCheckbox>
          <NButton
            size="tiny"
            tertiary
            type="error"
            style="align-self: center"
            @click="removeItem(idx)"
          >
            删
          </NButton>
        </div>
        <div class="evidence-block">
          <div class="evidence-head">证据要求（可选，不填则本条无需交证）</div>
          <div v-if="it.evidence.length" class="evidence-list">
            <NTag
              v-for="ev in it.evidence"
              :key="ev.key"
              size="small"
              closable
              :bordered="false"
              style="margin: 0 6px 6px 0"
              @close="removeEvidence(it, ev.key)"
            >
              {{ ev.label }}
            </NTag>
          </div>
          <div class="evidence-add">
            <NInput
              v-model:value="it.pendingName"
              placeholder="名称（可选）"
              size="small"
              style="width: 120px"
            />
            <NCheckboxGroup v-model:value="it.pendingParts">
              <NSpace>
                <NCheckbox
                  v-for="p in EVIDENCE_PART_OPTIONS"
                  :key="p.value"
                  :value="p.value"
                  :label="p.label"
                />
              </NSpace>
            </NCheckboxGroup>
            <NButton size="tiny" @click="addEvidence(it)">添加</NButton>
          </div>
        </div>
      </div>

      <NSpace justify="end" style="margin-top: 18px">
        <NButton @click="emit('cancel')">取消</NButton>
        <NButton type="primary" :loading="saving" @click="onSave">保存</NButton>
      </NSpace>
    </div>
  </NSpin>
</template>

<style scoped>
.edit-body {
  padding-bottom: 12px;
}

.items-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 8px 0 10px;
}

.items-head h2 {
  margin: 0;
  font-size: 15px;
}

.req {
  color: var(--color-error);
  margin-right: 2px;
}

.item-block {
  margin-bottom: 12px;
  padding: 10px 12px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
}

.item-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: flex-end;
}

.item-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.item-field-grow {
  flex: 1;
  min-width: 160px;
}

.item-field-label {
  font-size: 12px;
  color: var(--color-text-secondary);
  line-height: 1.2;
}

.item-score {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 13px;
  color: var(--color-text-secondary);
}

.evidence-block {
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px dashed var(--color-border);
}

.evidence-head {
  font-size: 12px;
  color: var(--color-text-muted);
  margin-bottom: 6px;
}

.evidence-add {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}
</style>
