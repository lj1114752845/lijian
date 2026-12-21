<script setup lang="ts">
/**
 * 文书预览 / 文书版式 / 表格版式：三套只读或编辑抽屉。
 * 列表页与「文书项」页都通过 expose 的 open* 方法打开，组件内部自管配置加载与保存。
 */
import { computed, defineAsyncComponent, onMounted, reactive, ref, shallowRef } from 'vue'
import {
  NButton,
  NDrawer,
  NDrawerContent,
  NEmpty,
  NScrollbar,
  NSpace,
  NSpin,
  useDialog,
  useMessage,
} from 'naive-ui'
import type { CeSheetFormHost } from '@sheet/ce-gui'
import type { SheetConfigData } from '@sheet/core'
import { getSheetConfig, updateSheetCeDocument, updateSheetRecordCeDocument } from '../../api/sheet'
import {
  RECORD_CE_EDITOR_OPTIONS,
  fillRecordCeDocument,
  recordPreviewColumnsFromConfig,
  resolveRecordCeDocumentForDesigner,
} from '../../sheet/recordCePreview'
import { CE_DEFAULT_PAGE_MARGINS, loadCePageMargins, withCePageMargins } from '../../sheet/cePageOptions'
import {
  createNursingApiExecutor,
  createNursingChildSheetSource,
  createNursingServerSql,
  createNursingTableSheetDataSource,
} from '../../sheet/hostAdapters'
import { normalizeCeDocument, stringifyCeDocument } from '../../sheet/ceDocument'
import { fillDefaultHeader, hasVisibleHeader } from '../../sheet/defaultHeader'
import {
  DESIGNER_SIDE_W,
  formDesignerDrawerWidth,
  previewDrawerWidthFor,
  tableDesignerDrawerWidth,
  type CeLayoutKind,
} from './drawerWidth'

/** 预览/版式才加载 CE 引擎 + 样式；列表页不碰 @sheet */
const CeSheetForm = defineAsyncComponent(async () => {
  const mod = await import('@sheet/ce-gui')
  await import('@sheet/ce-gui/style.css')
  return mod.CeSheetForm
})
const CeSheetDesigner = defineAsyncComponent(async () => {
  const mod = await import('@sheet/ce-gui')
  await import('@sheet/ce-gui/style.css')
  return mod.CeSheetDesigner
})

const message = useMessage()
const dialog = useDialog()

const cePageMargins = ref<number[]>([...CE_DEFAULT_PAGE_MARGINS])
const ceEditorOptions = computed(() => withCePageMargins(null, cePageMargins.value))
const recordCeEditorOptions = computed(() =>
  withCePageMargins(RECORD_CE_EDITOR_OPTIONS, cePageMargins.value),
)

onMounted(() => {
  void loadCePageMargins().then((m) => {
    cePageMargins.value = m
  })
})

/* ---------- 预览 ---------- */

const showPreview = ref(false)
const previewLoading = ref(false)
const previewConfig = ref<SheetConfigData | null>(null)
const previewDocument = shallowRef<unknown>({ main: [] })
const previewMeta = reactive({
  code: '',
  name: '',
  kind: 'form' as CeLayoutKind,
})
const previewHostWarnings = ref<string[]>([])
const previewDrawerWidth = ref(previewDrawerWidthFor('form'))
const previewIsTable = computed(() => previewMeta.kind === 'table')
const previewTitle = computed(() =>
  previewIsTable.value
    ? `表格预览 · ${previewMeta.name || previewMeta.code}`
    : `文书预览 · ${previewMeta.name || previewMeta.code}`,
)

const previewHost = computed<CeSheetFormHost>(() => ({
  confirm: (msg) =>
    new Promise((resolve) => {
      dialog.warning({
        title: '确认',
        content: msg,
        positiveText: '确定',
        negativeText: '取消',
        onPositiveClick: () => resolve(true),
        onNegativeClick: () => resolve(false),
        onClose: () => resolve(false),
      })
    }),
  api: createNursingApiExecutor((err) => {
    previewHostWarnings.value = [...previewHostWarnings.value.slice(-4), `API: ${err}`]
  }),
  serverSql: createNursingServerSql((err) => {
    previewHostWarnings.value = [...previewHostWarnings.value.slice(-4), `SQL: ${err}`]
  }),
  tableSheet: createNursingTableSheetDataSource((err) => {
    previewHostWarnings.value = [...previewHostWarnings.value.slice(-4), `子文书: ${err}`]
  }),
}))

const previewExternalParams = {
  CureNo: 'PREVIEW_CURE',
  Ward: '预览病区',
  WardName: '预览病区',
  WardId: 'W_PREVIEW',
  userId: 'U_PREVIEW',
  userName: '预览护士',
  deptCode: 'ICU',
  DeptCode: 'ICU',
  DeptName: '重症医学科',
  PatientName: '张三',
  BedNo: '12',
  Gender: '男',
  AgeText: '65岁',
  AgeYears: 65,
  Diagnosis: '社区获得性肺炎',
  AdmitDate: '2026-03-01',
  CareLevel: '一级护理',
  CareLevelCode: '1',
}

/**
 * 预览时把 `{{ParamKey}}` 展开成演示值（与脚本 `$Param` 的 mock 同源）。
 * 动态 import，保持列表页不加载 @sheet 引擎。
 */
async function withPreviewPlaceholders(doc: unknown, sheetName: string): Promise<unknown> {
  const { fillPlaceholders } = await import('@sheet/core')
  return fillPlaceholders(doc, { ...previewExternalParams, SheetName: sheetName || '' })
}

async function openFormPreview(code: string) {
  previewLoading.value = true
  previewHostWarnings.value = []
  previewConfig.value = null
  previewDocument.value = { main: [] }
  previewMeta.kind = 'form'
  previewDrawerWidth.value = previewDrawerWidthFor('form')
  showPreview.value = true
  try {
    const cfg = await getSheetConfig(code)
    previewMeta.code = cfg.code
    previewMeta.name = cfg.name
    previewConfig.value = cfg as unknown as SheetConfigData
    previewDocument.value = await withPreviewPlaceholders(
      normalizeCeDocument(cfg.ceDocument),
      cfg.name,
    )
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载文书预览失败')
    showPreview.value = false
  } finally {
    previewLoading.value = false
  }
}

async function openTablePreview(code: string) {
  previewLoading.value = true
  previewHostWarnings.value = []
  previewConfig.value = null
  previewDocument.value = { main: [] }
  previewMeta.kind = 'table'
  previewDrawerWidth.value = previewDrawerWidthFor('table')
  showPreview.value = true
  try {
    const cfg = await getSheetConfig(code)
    previewMeta.code = cfg.code
    previewMeta.name = cfg.name
    previewConfig.value = cfg as unknown as SheetConfigData
    const cols = recordPreviewColumnsFromConfig(cfg)
    previewDocument.value = await withPreviewPlaceholders(
      fillRecordCeDocument(
        resolveRecordCeDocumentForDesigner(cfg.recordCeDocument, cfg.name, cfg.items),
        cols,
        [],
      ),
      cfg.name,
    )
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载表格预览失败')
    showPreview.value = false
  } finally {
    previewLoading.value = false
  }
}

/* ---------- 文书版式（ce_document） ---------- */

const showDesigner = ref(false)
const designerLoading = ref(false)
const designerSaving = ref(false)
const designerConfig = ref<SheetConfigData | null>(null)
const designerDocument = shallowRef<unknown>({ main: [] })
const designerMeta = reactive({ code: '', name: '' })
const designerDrawerWidth = ref(formDesignerDrawerWidth())

/** 设计器插入 TableSheet 表头时按需 loadConfig；稳定引用避免 deep watch 重建 */
const designerChildSheetSource = createNursingChildSheetSource((err) => {
  message.warning(err)
})

async function openFormDesigner(code: string) {
  designerLoading.value = true
  designerConfig.value = null
  designerDocument.value = { main: [] }
  designerDrawerWidth.value = formDesignerDrawerWidth()
  showDesigner.value = true
  try {
    const cfg = await getSheetConfig(code)
    designerMeta.code = cfg.code
    designerMeta.name = cfg.name
    designerConfig.value = cfg as unknown as SheetConfigData
    designerDocument.value = normalizeCeDocument(cfg.ceDocument)
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载文书版式失败')
    showDesigner.value = false
  } finally {
    designerLoading.value = false
  }
}

async function saveDesignerDocument() {
  if (!designerMeta.code) return
  designerSaving.value = true
  try {
    await updateSheetCeDocument(
      designerMeta.code,
      stringifyCeDocument(designerDocument.value),
    )
    message.success('文书版式已保存')
  } catch (error) {
    message.error(error instanceof Error ? error.message : '文书版式保存失败')
  } finally {
    designerSaving.value = false
  }
}

/* ---------- 表格版式（recordCeDocument） ---------- */

const showRecordDesigner = ref(false)
const recordDesignerLoading = ref(false)
const recordDesignerSaving = ref(false)
const recordDesignerConfig = ref<SheetConfigData | null>(null)
const recordDesignerDocument = shallowRef<unknown>({ main: [] })
const recordDesignerMeta = reactive({ code: '', name: '' })
const recordDesignerDrawerWidth = ref(tableDesignerDrawerWidth())

async function openTableDesigner(code: string) {
  recordDesignerLoading.value = true
  recordDesignerConfig.value = null
  recordDesignerDocument.value = { main: [] }
  recordDesignerDrawerWidth.value = tableDesignerDrawerWidth()
  showRecordDesigner.value = true
  try {
    const cfg = await getSheetConfig(code)
    recordDesignerMeta.code = cfg.code
    recordDesignerMeta.name = cfg.name
    recordDesignerConfig.value = cfg as unknown as SheetConfigData
    recordDesignerDocument.value = resolveRecordCeDocumentForDesigner(
      cfg.recordCeDocument,
      cfg.name,
      cfg.items,
    )
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载表格版式失败')
    showRecordDesigner.value = false
  } finally {
    recordDesignerLoading.value = false
  }
}

async function saveRecordDesignerDocument() {
  if (!recordDesignerMeta.code) return
  recordDesignerSaving.value = true
  try {
    await updateSheetRecordCeDocument(
      recordDesignerMeta.code,
      stringifyCeDocument(recordDesignerDocument.value),
    )
    message.success('表格版式已保存')
  } catch (error) {
    message.error(error instanceof Error ? error.message : '表格版式保存失败')
  } finally {
    recordDesignerSaving.value = false
  }
}

/* ---------- 默认页眉 ---------- */

/**
 * 版式里「填充默认页眉」：把宿主定义的默认页眉写进 `doc.header`。
 * 只改内存里的版式草稿，点「保存」才落库；已有页眉时先确认再覆盖（正文不受影响）。
 */
function onFillDefaultHeader(target: 'form' | 'record') {
  const isRecord = target === 'record'
  const meta = isRecord ? recordDesignerMeta : designerMeta
  if (!meta.code) return
  const doc = isRecord ? recordDesignerDocument.value : designerDocument.value
  const apply = () => {
    const next = fillDefaultHeader(doc)
    if (isRecord) recordDesignerDocument.value = next
    else designerDocument.value = next
    message.success('已填入默认页眉，保存后生效')
  }
  if (!hasVisibleHeader(doc)) {
    apply()
    return
  }
  dialog.warning({
    title: '填充默认页眉',
    content: '当前版式已有页眉，填充会覆盖现有页眉内容；正文不受影响。',
    positiveText: '覆盖',
    negativeText: '取消',
    onPositiveClick: apply,
  })
}

defineExpose({ openFormPreview, openTablePreview, openFormDesigner, openTableDesigner })
</script>

<template>
  <!-- 文书预览 / 表格预览（只读）；宽随对应纸面 -->
  <NDrawer v-model:show="showPreview" placement="right" :width="previewDrawerWidth">
    <NDrawerContent
      :title="previewTitle"
      closable
      :native-scrollbar="false"
      body-content-style="height: 100%; display: flex; flex-direction: column; gap: 8px;"
    >
      <div v-if="previewHostWarnings.length" class="preview-warnings">
        <div v-for="(w, i) in previewHostWarnings" :key="i" class="preview-warning">{{ w }}</div>
      </div>
      <NSpin :show="previewLoading" class="preview-spin" description="加载预览…">
        <NScrollbar class="preview-scroll">
          <div class="preview-inner">
            <CeSheetForm
              v-if="previewConfig"
              :key="`${previewMeta.kind}:${previewMeta.code}`"
              :config="previewConfig"
              :document="previewDocument"
              :record="null"
              patient-id="P_PREVIEW"
              visit-id="V_PREVIEW"
              :operator="{ code: 'U_PREVIEW', name: '预览护士' }"
              :external-params="previewExternalParams"
              :host="previewHost"
              :editor-options="previewIsTable ? recordCeEditorOptions : ceEditorOptions"
              interaction-mode="readonly"
              ce-presentation="print"
            />
            <NEmpty v-else-if="!previewLoading" description="暂无配置" />
          </div>
        </NScrollbar>
      </NSpin>
    </NDrawerContent>
  </NDrawer>

  <!-- 文书版式（ce_document）；宽=竖版纸面+左右栏 -->
  <NDrawer
    v-model:show="showDesigner"
    placement="right"
    :width="designerDrawerWidth"
    :mask-closable="!designerSaving"
  >
    <NDrawerContent
      :title="`文书版式 · ${designerMeta.name || designerMeta.code}`"
      closable
      :native-scrollbar="false"
      body-content-style="height: 100%; display: flex; flex-direction: column; padding: 0; overflow: hidden;"
    >
      <div class="designer-shell">
        <div class="designer-toolbar">
          <span class="muted designer-hint">左侧插入字段；右侧改控件属性；排版条可插表格微调</span>
          <NSpace :size="8">
            <NButton
              size="small"
              :disabled="!designerConfig || designerLoading"
              title="把默认页眉写进版式页眉区（占位符存原文，打印时展开）"
              @click="onFillDefaultHeader('form')"
            >
              填充默认页眉
            </NButton>
            <NButton
              size="small"
              type="primary"
              :loading="designerSaving"
              :disabled="!designerConfig || designerLoading"
              @click="saveDesignerDocument"
            >
              保存文书版式
            </NButton>
          </NSpace>
        </div>
        <NSpin :show="designerLoading" class="designer-spin">
          <CeSheetDesigner
            v-if="designerConfig"
            :key="`${designerMeta.code}`"
            v-model:document="designerDocument"
            :config="designerConfig"
            :child-sheet-source="designerChildSheetSource"
            :editor-options="ceEditorOptions"
            :side-width="DESIGNER_SIDE_W"
            show-zone-switch
          />
          <NEmpty v-else-if="!designerLoading" description="暂无配置" />
        </NSpin>
      </div>
    </NDrawerContent>
  </NDrawer>

  <!-- 表格版式（recordCeDocument）；横版表，列随文书项，拖列宽后保存 -->
  <NDrawer
    v-model:show="showRecordDesigner"
    placement="right"
    :width="recordDesignerDrawerWidth"
    :mask-closable="!recordDesignerSaving"
  >
    <NDrawerContent
      :title="`表格版式 · ${recordDesignerMeta.name || recordDesignerMeta.code}`"
      closable
      :native-scrollbar="false"
      body-content-style="height: 100%; display: flex; flex-direction: column; padding: 0; overflow: hidden;"
    >
      <div class="designer-shell">
        <div class="designer-toolbar">
          <span class="muted designer-hint">
            护理记录横版表格版式。列来自「文书项」；拖列宽后保存（勿增删列改结构）。
          </span>
          <NSpace :size="8">
            <NButton
              size="small"
              :disabled="!recordDesignerConfig || recordDesignerLoading"
              title="把默认页眉写进版式页眉区（占位符存原文，打印时展开）"
              @click="onFillDefaultHeader('record')"
            >
              填充默认页眉
            </NButton>
            <NButton
              size="small"
              type="primary"
              :loading="recordDesignerSaving"
              :disabled="!recordDesignerConfig || recordDesignerLoading"
              @click="saveRecordDesignerDocument"
            >
              保存表格版式
            </NButton>
          </NSpace>
        </div>
        <NSpin :show="recordDesignerLoading" class="designer-spin">
          <CeSheetDesigner
            v-if="recordDesignerConfig"
            :key="`rec-${recordDesignerMeta.code}`"
            v-model:document="recordDesignerDocument"
            :config="recordDesignerConfig"
            :editor-options="recordCeEditorOptions"
            :side-width="0"
            show-zone-switch
          />
          <NEmpty v-else-if="!recordDesignerLoading" description="暂无配置" />
        </NSpin>
      </div>
    </NDrawerContent>
  </NDrawer>
</template>

<style scoped src="./SheetPreviewDesigner.css"></style>
