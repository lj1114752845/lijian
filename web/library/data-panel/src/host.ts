/**
 * 宿主必须实现的能力（质控 / 大屏各自接线）。
 * 库内不发起业务 HTTP，不解析登录态。
 *
 * `@Xxx` 一律在库内用面板 vars 解析成字面量后再调 Host；
 * 宿主 / 服务端只负责执行存过（及 toolbar 的 requestApi），不再解变量。
 */
export interface DataPanelHost {
  /**
   * 调用存储过程，返回首个结果集（列别名 → 字符串）。
   * [args] 已是字面量（`@Xxx` 已在本地解析）。
   */
  callProcedure(procedure: string, args: string[]): Promise<Record<string, string>[]>

  /**
   * 同源业务 API（如 toolbar optionsFrom）。
   * path 为相对 `/api` 的路径，如 `/lookups/depts`。
   * 返回值应为已解包的业务 data（不是 ApiResult 外壳）。
   */
  requestApi?<T = unknown>(path: string, init?: RequestInit): Promise<T>
}

/** provide / inject 键 */
export const DATA_PANEL_HOST_KEY = Symbol('lijian.dataPanel.host')

/** 可选：编辑态关掉图表 autoresize 等 */
export const DATA_PANEL_EDITING_KEY = Symbol('lijian.dataPanel.editing')
