import { logger } from '../utils/logger'

/**
 * CE 文档进 Editor 前必须是可 structuredClone 的纯 JSON。
 * Vue 深响应 Proxy 会触发 DataCloneError，故统一 JSON 往返脱壳。
 */
export function clonePlainCeDocument(document: unknown): unknown {
  if (document == null || document === '') return { main: [] }
  try {
    return JSON.parse(JSON.stringify(document)) as unknown
  } catch (e) {
    // 禁止静默变成空文档（会抹掉版式）；交给调用方失败处理
    logger.warn('[ce] clonePlainCeDocument failed', e)
    throw e instanceof Error ? e : new Error('[ce] clonePlainCeDocument failed')
  }
}
