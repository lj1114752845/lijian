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

export type AuthSession = LoginResponse

export interface ApiResult<T = unknown> {
  code: number
  message: string
  data: T | null
}
