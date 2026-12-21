import type { SheetListener } from '../types/events'
import { logger } from '../utils/logger'

type AnyListener = (...args: unknown[]) => void

/**
 * 轻量事件发射器：subscribe 返回退订函数（文档 6.1）。
 * listener 抛出的异常只记日志，不影响其他 listener。
 */
export class Emitter {
  private readonly listeners = new Map<keyof SheetListener, Set<AnyListener>>()

  subscribe(listener: SheetListener): () => void {
    const entries: Array<[keyof SheetListener, AnyListener]> = []
    for (const key of Object.keys(listener) as Array<keyof SheetListener>) {
      const fn = listener[key]
      if (typeof fn !== 'function') continue
      // 包一层：同一函数二次 subscribe 不再因 Set 去重导致一次退订全清
      const raw = fn as unknown as AnyListener
      const wrapped: AnyListener = (...args) => raw(...args)
      const set = this.listeners.get(key)
      if (set) set.add(wrapped)
      else this.listeners.set(key, new Set([wrapped]))
      entries.push([key, wrapped])
    }
    return () => {
      for (const [key, fn] of entries) {
        this.listeners.get(key)?.delete(fn)
      }
    }
  }

  emit<K extends keyof SheetListener>(
    event: K,
    ...args: Parameters<NonNullable<SheetListener[K]>>
  ): void {
    const set = this.listeners.get(event)
    if (!set) return
    for (const fn of [...set]) {
      try {
        fn(...(args as unknown[]))
      } catch (err) {
        logger.warn(`[emitter] listener error on "${event}"`, err)
      }
    }
  }
}
