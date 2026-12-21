import type { ComputedRef, InjectionKey } from 'vue'
import type {
  ApiExecutor,
  ConfirmHandler,
  CrossSheetData,
  ServerSqlExecutor,
  TableSheetDataSource,
} from '@sheet/core'

export interface MobileSheetFormHost {
  confirm?: ConfirmHandler
  api?: ApiExecutor
  serverSql?: ServerSqlExecutor
  crossSheetData?: CrossSheetData
  tableSheet?: TableSheetDataSource
  uploadFile?: (args: {
    file: File
    itemCode: string
    controlType: 'Image' | 'Video' | 'File'
  }) => Promise<{ url: string; name: string }>
  /** 按 url 取资源表原名，补全 text */
  resolveUploadName?: (url: string) => Promise<string | null>
  deleteUpload?: (ref: { url: string; name?: string }) => Promise<void>
}

export const MOBILE_SHEET_HOST_KEY: InjectionKey<ComputedRef<MobileSheetFormHost | undefined>> =
  Symbol('mobileSheetHost')
