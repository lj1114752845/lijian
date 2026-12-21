import type { DataPanelHost } from '@lijian/data-panel'
import { callQcHomeProc } from '../api/qcHomeChart'
import { request } from '../api/http'

/** 质控宿主：存过 + 同源 API（toolbar optionsFrom） */
export const qcDataPanelHost: DataPanelHost = {
  callProcedure(procedure, args) {
    return callQcHomeProc({ procedure, args })
  },
  requestApi(path, init) {
    return request(path, init)
  },
}
