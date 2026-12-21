import type { InjectionKey, Ref } from 'vue'

import type { ApiExecutor, ConfirmHandler, CrossSheetData, ServerSqlExecutor, SheetUploadRef } from '@sheet/core'

/** SheetForm 宿主：引擎能力 + 上传（Image/Video/File 需 uploadFile） */
export interface SheetFormHost {
  confirm?: ConfirmHandler
  api?: ApiExecutor
  serverSql?: ServerSqlExecutor
  crossSheetData?: CrossSheetData
  /**
   * 上传文件；须返回 url + name（写入 value / text）。
   * Image / Video / File 可编态调用；未实现则提示「宿主未提供上传」。
   */
  uploadFile?: (args: {
    file: File
    itemCode: string
    controlType: 'Image' | 'Video' | 'File'
  }) => Promise<SheetUploadRef>
  /**
   * 可选：按 url 解析上传原名（库表 fileName）。
   * 回显时若 text 缺失或等于 URL 末段，MediaField 会调此补全展示名。
   */
  resolveUploadName?: (url: string) => Promise<string | null>
  /** 可选：按 url 删除远端资源（UI 移除时调用） */
  deleteUpload?: (ref: { url: string; name?: string }) => Promise<void>
}

export const SHEET_FORM_HOST_KEY: InjectionKey<Ref<SheetFormHost | undefined>> = Symbol(
  'sheetFormHost',
)
