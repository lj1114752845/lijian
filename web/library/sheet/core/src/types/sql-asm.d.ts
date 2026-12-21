/**
 * sql.js 纯 JS（asm.js）构建的模块声明。
 * UMD 导出形态：Node CJS 下 `exports.Module = initSqlJs`（同时 `module.exports.default`），
 * Vite/vitest 互操作下 default 为 initSqlJs 本体——两个入口都声明，
 * 运行期在 sqlEngine.resolveInitFn 中归一。
 */
declare module 'sql.js/dist/sql-asm.js' {
  import type { SqlJsStatic } from 'sql.js'

  const initSqlJs: SqlJsStatic
  export default initSqlJs
  export const Module: SqlJsStatic
}
