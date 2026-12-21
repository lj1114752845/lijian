/**
 * 文书模板的导出 / 导入（含编码冲突改码）全流程。
 * 状态与校验都在本模块内；导入成功后通过 deps.reload 让页面刷新列表。
 */
import { ref, type Ref } from 'vue'
import { useMessage } from 'naive-ui'
import { checkSheetCodesExist, exportSheets, importSheets } from '../../api/sheet'
import type { SheetSummary, SheetTransferPackage } from '../../api/sheet'

export type ImportRemapRow = {
  key: number
  originalCode: string
  name: string
  /** 最终写入的编码；冲突行须改成库中不存在的值 */
  importCode: string
  /** 原编码在库中已存在 */
  conflict: boolean
  hint: string
}

type ImportSheetJson = {
  code?: string
  name?: string
  items?: Array<{
    extProperties?: unknown
    [k: string]: unknown
  }>
  [k: string]: unknown
}

export interface SheetTransferDeps {
  /** 当前页文书列表，用于「导出本页」 */
  summaries: Ref<SheetSummary[]>
  /** 当前页码，用于导出文件名 */
  pageNo: () => number
  /** 导入成功后刷新列表 */
  reload: () => void
}

/** 编码改码时同步改写子文书引用（extProperties.childSheetCode） */
export function applyCodeRemapToExt(ext: unknown, codeMap: Record<string, string>): unknown {
  if (ext == null) return ext
  let obj: Record<string, unknown> | null = null
  if (typeof ext === 'string') {
    const t = ext.trim()
    if (!t) return ext
    try {
      const parsed = JSON.parse(t) as unknown
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
        obj = { ...(parsed as Record<string, unknown>) }
      } else return ext
    } catch {
      return ext
    }
  } else if (typeof ext === 'object' && !Array.isArray(ext)) {
    obj = { ...(ext as Record<string, unknown>) }
  } else {
    return ext
  }
  const child = obj.childSheetCode
  if (typeof child === 'string' && codeMap[child]) {
    obj.childSheetCode = codeMap[child]
  }
  return typeof ext === 'string' ? JSON.stringify(obj) : obj
}

export function buildRemappedPackage(
  pkg: SheetTransferPackage,
  rows: ImportRemapRow[],
): SheetTransferPackage {
  const codeMap: Record<string, string> = {}
  for (const row of rows) {
    const from = row.originalCode
    const to = row.importCode.trim()
    if (from && to && from !== to) codeMap[from] = to
  }
  const sheets = (pkg.sheets as ImportSheetJson[]).map((raw) => {
    const from = String(raw.code ?? '').trim()
    const nextCode = codeMap[from] ?? from
    const items = Array.isArray(raw.items)
      ? raw.items.map((item) => ({
          ...item,
          extProperties: applyCodeRemapToExt(item.extProperties, codeMap),
        }))
      : raw.items
    return { ...raw, code: nextCode, items }
  })
  return { ...pkg, sheets }
}

function downloadJson(filename: string, text: string) {
  const blob = new Blob([text], { type: 'application/json;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  a.click()
  URL.revokeObjectURL(url)
}

export function useSheetTransfer(deps: SheetTransferDeps) {
  const message = useMessage()

  const exporting = ref(false)
  const importOpen = ref(false)
  const importText = ref('')
  const importing = ref(false)
  /** paste=粘贴 JSON；remap=改冲突编码后导入 */
  const importStep = ref<'paste' | 'remap'>('paste')
  const importChecking = ref(false)
  const importPkg = ref<SheetTransferPackage | null>(null)
  const importRows = ref<ImportRemapRow[]>([])

  function resetImportState() {
    importText.value = ''
    importStep.value = 'paste'
    importPkg.value = null
    importRows.value = []
    importing.value = false
    importChecking.value = false
  }

  async function onExportCodes(codes: string[], fileTag?: string) {
    const list = codes.map((c) => c.trim()).filter(Boolean)
    if (!list.length) {
      message.warning('没有可导出的文书')
      return
    }
    exporting.value = true
    try {
      const pkg = await exportSheets(list)
      const text = JSON.stringify(pkg, null, 2)
      const tag = fileTag?.trim() || (list.length === 1 ? list[0]! : `page-${list.length}`)
      downloadJson(`sheet-templates-${tag}.json`, text)
      try {
        await navigator.clipboard.writeText(text)
        message.success(`已导出 ${list.length} 份文书（并复制到剪贴板）`)
      } catch {
        message.success(`已导出 ${list.length} 份文书`)
      }
    } catch (error) {
      message.error(error instanceof Error ? error.message : '导出失败')
    } finally {
      exporting.value = false
    }
  }

  function onExportPage() {
    void onExportCodes(
      deps.summaries.value.map((s) => s.code),
      `page-${deps.pageNo()}`,
    )
  }

  function openImport() {
    resetImportState()
    importOpen.value = true
  }

  function closeImport() {
    importOpen.value = false
  }

  /** 返回到粘贴步骤（改码页的「返回」） */
  function backToPaste() {
    importStep.value = 'paste'
  }

  async function pasteIntoImport() {
    try {
      const text = await navigator.clipboard.readText()
      if (!text.trim()) {
        message.warning('剪贴板为空')
        return
      }
      importText.value = text
      importStep.value = 'paste'
    } catch {
      message.warning('无法读取剪贴板，请手动粘贴')
    }
  }

  function onImportFileChange(ev: Event) {
    const input = ev.target as HTMLInputElement
    const file = input.files?.[0]
    input.value = ''
    if (!file) return
    const reader = new FileReader()
    reader.onload = () => {
      importText.value = typeof reader.result === 'string' ? reader.result : ''
      importStep.value = 'paste'
    }
    reader.onerror = () => message.error('读取文件失败')
    reader.readAsText(file, 'utf-8')
  }

  function parseImportPackage(raw: string): SheetTransferPackage | null {
    let pkg: SheetTransferPackage
    try {
      pkg = JSON.parse(raw) as SheetTransferPackage
    } catch {
      message.error('JSON 无效')
      return null
    }
    if (!pkg || typeof pkg !== 'object' || !Array.isArray(pkg.sheets)) {
      message.error('不是有效的文书导入包（需含 sheets 数组）')
      return null
    }
    if (!pkg.sheets.length) {
      message.error('导入包中没有文书')
      return null
    }
    return pkg
  }

  /** 本地校验：空码 / 包内撞码；并刷新行 hint。返回是否全部可提交。 */
  function validateImportRowsLocal(existingOnServer: Set<string>): boolean {
    const used = new Map<string, number>()
    let ok = true
    for (const row of importRows.value) {
      const code = row.importCode.trim()
      row.hint = ''
      if (!code) {
        row.hint = '请填写导入编码'
        ok = false
        continue
      }
      const prev = used.get(code)
      if (prev != null) {
        row.hint = `与第 ${prev + 1} 行导入编码重复`
        ok = false
        continue
      }
      used.set(code, row.key)
      if (existingOnServer.has(code)) {
        row.hint = '编码已存在，请改成新编码'
        row.conflict = true
        ok = false
      }
    }
    return ok
  }

  async function onImportCheckCodes() {
    const raw = importText.value.trim()
    if (!raw) {
      message.warning('请粘贴或选择 JSON 文件')
      return
    }
    const pkg = parseImportPackage(raw)
    if (!pkg) return

    const sheets = pkg.sheets as ImportSheetJson[]
    const codes = sheets.map((s) => String(s.code ?? '').trim()).filter(Boolean)
    if (!codes.length) {
      message.error('导入包中文书编码均为空')
      return
    }
    const dupInPkg = codes.filter((c, i) => codes.indexOf(c) !== i)
    if (dupInPkg.length) {
      message.error(`包内编码重复：${[...new Set(dupInPkg)].join('、')}`)
      return
    }

    importChecking.value = true
    try {
      const { existing } = await checkSheetCodesExist(codes)
      const existSet = new Set(existing)
      importPkg.value = pkg
      importRows.value = sheets.map((s, idx) => {
        const originalCode = String(s.code ?? '').trim()
        const conflict = existSet.has(originalCode)
        return {
          key: idx,
          originalCode,
          name: String(s.name ?? originalCode),
          importCode: originalCode,
          conflict,
          hint: conflict ? '编码已存在，请改成新编码后再导入' : '',
        }
      })
      importStep.value = 'remap'
      const n = existSet.size
      if (n > 0) {
        message.warning(`有 ${n} 个编码已存在，请改成不重复的新编码后再导入`)
      } else {
        message.success('编码均可用，确认后即可导入')
      }
    } catch (error) {
      message.error(error instanceof Error ? error.message : '检查编码失败')
    } finally {
      importChecking.value = false
    }
  }

  async function onImportConfirm() {
    if (importStep.value === 'paste') {
      await onImportCheckCodes()
      return
    }
    const pkg = importPkg.value
    if (!pkg || !importRows.value.length) {
      message.warning('请先检查编码')
      return
    }

    const candidates = importRows.value.map((r) => r.importCode.trim()).filter(Boolean)
    importing.value = true
    try {
      const { existing } = await checkSheetCodesExist(candidates)
      const existSet = new Set(existing)
      if (!validateImportRowsLocal(existSet)) {
        message.warning('请先消除重复编码（改成库中不存在的新编码）')
        return
      }
      const remapped = buildRemappedPackage(pkg, importRows.value)
      const result = await importSheets(remapped)
      const parts: string[] = []
      if (result.imported.length) parts.push(`新增 ${result.imported.length}`)
      if (result.skipped.length) parts.push(`跳过 ${result.skipped.length}`)
      if (result.failed.length) parts.push(`失败 ${result.failed.length}`)
      if (result.failed.length) {
        const detail = result.failed
          .slice(0, 5)
          .map((f) => `${f.code}: ${f.reason}`)
          .join('；')
        message.warning(`${parts.join('，') || '无变更'}。${detail}`)
      } else if (result.skipped.length && !result.imported.length) {
        message.warning(parts.join('，') || '全部跳过（编码已存在）')
      } else if (result.imported.length) {
        message.success(parts.join('，') || '导入完成')
      } else {
        message.info(parts.join('，') || '无变更')
      }
      importOpen.value = false
      resetImportState()
      deps.reload()
    } catch (error) {
      message.error(error instanceof Error ? error.message : '导入失败')
    } finally {
      importing.value = false
    }
  }

  return {
    exporting,
    importOpen,
    importText,
    importing,
    importStep,
    importChecking,
    importPkg,
    importRows,
    onExportCodes,
    onExportPage,
    openImport,
    closeImport,
    backToPaste,
    pasteIntoImport,
    onImportFileChange,
    onImportCheckCodes,
    onImportConfirm,
    resetImportState,
  }
}

/** 导入改码表格列（视图层，留在页面侧调用；类型与行结构同源） */
export type { ImportRemapRow as SheetImportRemapRow }
