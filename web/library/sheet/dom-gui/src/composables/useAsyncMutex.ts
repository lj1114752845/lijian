/**
 * 串行化异步任务：多行 init / setFieldValue 共用，避免引擎竞态。
 */
export function createAsyncMutex(): {
  run: <T>(fn: () => Promise<T> | T) => Promise<T>
} {
  let tail: Promise<unknown> = Promise.resolve()

  function run<T>(fn: () => Promise<T> | T): Promise<T> {
    const next = tail.then(fn, fn)
    tail = next.then(
      () => undefined,
      () => undefined,
    )
    return next
  }

  return { run }
}
