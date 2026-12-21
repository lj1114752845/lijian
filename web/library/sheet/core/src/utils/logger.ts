/**
 * 可注入的日志出口（默认 console，带 [sheet-core] 前缀）。
 * 循环截断、脚本求值异常等告警统一走这里。
 * 注：经 globalThis 索引访问 console，不依赖 DOM/node 类型声明（纯库无环境依赖）。
 */

export type LogFn = (...args: unknown[]) => void

export interface Logger {
  debug: LogFn
  info: LogFn
  warn: LogFn
  error: LogFn
}

const noop: LogFn = () => {}

const host = globalThis as unknown as {
  console?: Partial<Logger>
}

const consoleLogger: Logger = {
  debug: (...args) => (host.console?.debug ?? noop)('[sheet-core]', ...args),
  info: (...args) => (host.console?.info ?? noop)('[sheet-core]', ...args),
  warn: (...args) => (host.console?.warn ?? noop)('[sheet-core]', ...args),
  error: (...args) => (host.console?.error ?? noop)('[sheet-core]', ...args),
}

let current: Logger = consoleLogger

/** 注入自定义日志实现（可部分覆盖） */
export function setLogger(next: Partial<Logger>): void {
  current = { ...current, ...next }
}

/** 恢复默认 console 实现 */
export function resetLogger(): void {
  current = consoleLogger
}

export const logger: Logger = {
  debug: (...args) => current.debug(...args),
  info: (...args) => current.info(...args),
  warn: (...args) => current.warn(...args),
  error: (...args) => current.error(...args),
}
