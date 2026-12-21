import { request } from './http'

export interface QcHomeProcRequest {
  procedure: string
  /** 字面量，按序传给存过（无程序注入变量） */
  args: string[]
}

/** 仅执行存过，返回结果行；数据解析（parse）在面板侧 */
export function callQcHomeProc(body: QcHomeProcRequest): Promise<Record<string, string>[]> {
  return request(`/qc/home/proc`, {
    method: 'POST',
    body: JSON.stringify(body),
  })
}
