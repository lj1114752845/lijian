/**
 * 后端 ApiResult 及登录接口传输类型（与 nursing-server 的 DTO 对齐）
 */

export interface DataScopeData {
  all: boolean
  wards: string[]
  depts: string[]
}

export interface UserScopeOption {
  id: number
  code: string
  name: string
  type: string
  parentId: number | null
}

export interface CurrentUserVo {
  id: number
  empNo: string
  name: string
  reserved: boolean
  roles: string[]
  permissions: string[]
  dataScope: DataScopeData
  defaultDeptId: number | null
  defaultDeptName: string | null
  scopes?: UserScopeOption[]
  phone?: string | null
  jobTitle?: string | null
  email?: string | null
  avatar?: string | null
}

export interface LoginResponse {
  accessToken: string
  refreshToken: string
  tokenType: string
  expiresIn: number
  user: CurrentUserVo
}

/** 持久化的登录会话：与登录/刷新接口返回体一致 */
export type AuthSession = LoginResponse

/** 后端统一响应包装：code=1 成功 */
export interface ApiResult<T = unknown> {
  code: number
  message: string
  data: T | null
}
