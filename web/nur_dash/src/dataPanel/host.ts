import type { DataPanelHost } from '@lijian/data-panel'
import { callDashProcedure } from '../api/dashProc'
import { request } from '../api/http'

/**
 * 大屏 Host：只把已在本地解析好的字面量交给存过接口。
 * `@WardCode` 等由面板用 useDashVars / :vars 在本地展开，不再随请求上送 vars。
 */
export const dashDataPanelHost: DataPanelHost = {
  callProcedure(procedure, args) {
    return callDashProcedure({ procedure, args })
  },
  requestApi(path, init) {
    return request(path, init)
  },
}
