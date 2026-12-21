import { request } from './http'

export interface DashProcCallRequest {
  procedure: string
  /** 字面量入参（`@Xxx` 须已在本地解析） */
  args: string[]
}

/** 执行面板配置的存储过程，返回首个结果集（列别名 → 字符串） */
export function callDashProcedure(body: DashProcCallRequest): Promise<Record<string, string>[]> {
  return request('/dash/procedures/call', {
    method: 'POST',
    body: JSON.stringify(body),
  })
}
