import type { CeSheetFormHost } from '@sheet/ce-gui'

/**
 * 质控只读预览宿主：不接 sheet-runtime（QC 账号通常无 clinical/sheet 权限）。
 * 已归档明细由 record.details 注入，脚本侧查库/HTTP 一律空结果。
 */
export function createQcPreviewHost(
  confirm: (msg: string) => Promise<boolean>,
  onWarn?: (message: string) => void,
): CeSheetFormHost {
  return {
    confirm,
    api: {
      async get() {
        onWarn?.('预览未代理文书 API')
        return null
      },
      async post() {
        onWarn?.('预览未代理文书 API')
        return null
      },
    },
    serverSql: {
      async query() {
        onWarn?.('预览未执行文书 SQL')
        return []
      },
    },
    tableSheet: {
      async loadConfig(sheetCode: string) {
        onWarn?.(`预览未加载子文书：${sheetCode}`)
        throw new Error('质控预览不加载子文书')
      },
      async loadRecords(ids: string[]) {
        return ids.map(() => null)
      },
    },
  }
}
