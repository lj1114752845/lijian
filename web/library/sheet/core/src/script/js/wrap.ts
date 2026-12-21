/**
 * new Function 包装：async IIFE 统一三种脚本形态——
 * - 直接 `return { value: 'x', text: 'x', score: 5, ... }`（统一契约：key=自身属性名）
 * - `async function main(ctx){...} return main(ctx);`（调用点的 ctx 解析到外层注入形参）
 * - 顶层 `return await utils.api.get(...)`（非 async 函数体中会 SyntaxError，必须 async 包装）
 *
 * 注：new Function 需要运行环境 CSP 允许 'unsafe-eval'（配置脚本视为可信）。
 */

export type InjectedCrossAccessor = (
  sheet: string,
  field: string,
) => { value: string | null; text: string | null } | null

export type InjectedBuiltins = Record<string, (...args: unknown[]) => unknown>

/** 注入脚本的 __f 对象：`__f[code]` 属性访问返回字段快照（Proxy 实现） */
export type InjectedFields = {
  readonly [code: string]: {
    code: string
    value: string | null
    text: string | null
    additionalText: string | null
    score: number
  }
}

export type CompiledJsFunction = (
  fields: InjectedFields,
  crossAccessor: InjectedCrossAccessor,
  param: Record<string, unknown>,
  data: Record<string, unknown>,
  builtins: InjectedBuiltins,
  utils: unknown,
  ctx: unknown,
) => unknown

const COMPILED_JS_CACHE_MAX = 256
const compiledBySource = new Map<string, CompiledJsFunction>()

/** 编译脚本为工厂函数（编译期语法错误在此抛出；同 source 复用 new Function 结果）。只注入 `utils`。 */
export function compileJsFunction(source: string): CompiledJsFunction {
  const hit = compiledBySource.get(source)
  if (hit) {
    compiledBySource.delete(source)
    compiledBySource.set(source, hit)
    return hit
  }
  const factory = new Function(
    '__f',
    '__cross',
    '__param',
    '__data',
    '__builtins',
    'utils',
    'ctx',
    '"use strict"; return (async () => {\n' + source + '\n})();',
  ) as CompiledJsFunction
  compiledBySource.set(source, factory)
  if (compiledBySource.size > COMPILED_JS_CACHE_MAX) {
    const oldest = compiledBySource.keys().next().value
    if (oldest != null) compiledBySource.delete(oldest)
  }
  return factory
}
