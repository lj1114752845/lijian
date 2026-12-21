import type { ApiExecutor, ConfirmHandler, ServerSqlExecutor } from '@sheet/core'
import { showConfirmDialog } from 'vant'

import { execSheetSql, proxySheetHttp } from './api/sheet'

export function createConfirm(): ConfirmHandler {
  return async (message: string) => {
    try {
      await showConfirmDialog({ title: '确认', message })
      return true
    } catch {
      return false
    }
  }
}

export function createServerSql(onError?: (message: string) => void): ServerSqlExecutor {
  return {
    async query(sql, context) {
      const res = await execSheetSql({
        sql,
        params: context.params as Record<string, unknown>,
        fields: context.fields as unknown as Record<string, unknown>,
        crossSheetData: context.crossSheetData as unknown as Record<string, unknown>,
      })
      if (res.error) onError?.(res.error)
      return res.rows ?? []
    },
  }
}

export function createApiExecutor(onError?: (message: string) => void): ApiExecutor {
  return {
    async get(url: string) {
      const res = await proxySheetHttp({ method: 'GET', url })
      if (res.error) {
        onError?.(res.error)
        return Promise.reject(new Error(res.error))
      }
      const body = res.data
      if (body && typeof body === 'object' && 'code' in body) {
        const wrapped = body as { code: number; data?: unknown }
        if (wrapped.code === 1) return wrapped.data
      }
      return body
    },
    async post(url: string, data?: unknown) {
      const res = await proxySheetHttp({ method: 'POST', url, body: data })
      if (res.error) {
        onError?.(res.error)
        return Promise.reject(new Error(res.error))
      }
      const body = res.data
      if (body && typeof body === 'object' && 'code' in body) {
        const wrapped = body as { code: number; data?: unknown }
        if (wrapped.code === 1) return wrapped.data
      }
      return body
    },
  }
}
