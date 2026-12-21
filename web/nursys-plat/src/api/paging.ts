export interface PageResult<T> {
  list: T[]
  total: number
  page: number
  pageSize: number
}

export interface PageParams {
  page?: number
  pageSize?: number
}

/** 写入 page / pageSize；第二参只认 PageParams。 */
export function appendPageParams(q: URLSearchParams, params?: PageParams | null) {
  if (params?.page != null) q.set('page', String(params.page))
  if (params?.pageSize != null) q.set('pageSize', String(params.pageSize))
}
