/**
 * JS 脚本源码改写（窄模式正则，按序执行）：
 * 1. `{self}`             → __f["<当前字段码>"]
 * 2. `{code}`             → 单字母标识符不加引号（`{c}` 循环变量）；其余一律加引号
 *                            （避免 `{TAB_HIDE}` 被改成 `__f[TAB_HIDE]` 当未定义变量）
 * 3. `@VTALS.体温`        → __cross("VTALS","体温")（字段名字符集排除 `?`，保住 `?.` 可选链）
 * 4. `$Param.x`           → __param.x
 * 5. `$Score`             → ctx.context.score（文书总分）
 * 6. `$builtin(`          → __builtins.builtin(
 *
 * `{ operations: [...] }` 等对象字面量因含空格/冒号/逗号天然不匹配。
 * 已知局限：改写会穿透字符串字面量与模板字符串（语料中无此用法）。
 */

/** 仅单字母可作 forEach 循环变量（`fields.filter(c => !{c}.value)`） */
const LOOP_VAR_RE = /^[A-Za-z_]$/

const BUILTIN_NAMES =
  'now|formatDate|addDays|sum|avg|max|min|join|round|iif|coalesce|concat|contains|substr|calcBMI|bmiCategory|riskLevel'

export interface PreprocessResult {
  source: string
  /** 收集到的跨文书引用（供执行前预解析） */
  crossRefs: Array<{ sheet: string; field: string }>
}

export function preprocessJs(script: string, currentFieldCode: string): PreprocessResult {
  let out = script
  const crossRefs: Array<{ sheet: string; field: string }> = []

  // 1. {self} → 当前脚本所属字段
  out = out.replace(/\{self\}/g, `__f[${JSON.stringify(currentFieldCode)}]`)

  // 2. {code} → 字段访问器（单字母裸写，其余加引号）
  out = out.replace(/\{([A-Za-z0-9_.$一-鿿]+)\}/g, (_m, inner: string) => {
    return LOOP_VAR_RE.test(inner) ? `__f[${inner}]` : `__f[${JSON.stringify(inner)}]`
  })

  // 3. @Sheet.字段 → 跨文书访问器
  out = out.replace(
    /@([A-Za-z_$][A-Za-z0-9_$]*)\.([^\s,;()"'[\]{}?.]+)/g,
    (_m, sheet: string, field: string) => {
      crossRefs.push({ sheet, field })
      return `__cross(${JSON.stringify(sheet)}, ${JSON.stringify(field)})`
    },
  )

  // 4. $Param.x → 参数
  out = out.replace(/\$Param\.([A-Za-z_$][A-Za-z0-9_$]*)/g, (_m, member: string) => {
    return `__param.${member}`
  })

  // 4b. $Data.源.属性… → __data["源"]["属性"]…（数字源码如 0010 不能用点属性）
  out = out.replace(
    /\$Data\.([A-Za-z0-9_一-鿿]+(?:\.[A-Za-z0-9_一-鿿]+)*)/gi,
    (_m, path: string) => {
      return (
        '__data' +
        path
          .split('.')
          .map((p) => `[${JSON.stringify(p)}]`)
          .join('')
      )
    },
  )
  // 孤立 $Data / $DATA → __data
  out = out.replace(/\$Data\b/gi, '__data')

  // 5. $Score → 文书总分（与 triggerFields $SCORE 同源）
  out = out.replace(/\$Score\b/gi, 'ctx.context.score')

  // 6. $builtin( → 内置函数
  out = out.replace(new RegExp(`\\$(${BUILTIN_NAMES})\\s*\\(`, 'g'), (_m, name: string) => {
    return `__builtins.${name}(`
  })

  return { source: out, crossRefs }
}
