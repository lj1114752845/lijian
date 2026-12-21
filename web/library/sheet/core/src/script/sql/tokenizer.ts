/**
 * SQL 词法分析（方言改写 rewrite.ts 专用）。
 * 只保留改写所需的最小能力：
 * - 字符串：单引号包围，'' 转义
 * - 数字：整数/小数
 * - word：标识符与关键字（不区分，改写层无需关键字判断）
 * - ref：`@` 起始整体读入（@Item.0010.Value / @VTALS.体温，含点号链）
 * - param：`$` 起始整体读入（$Param.deptCode / $now / $calcBMI，含点号链）
 * - `--` 行注释跳过；容忍尾部 `;`
 */

export interface Token {
  type: 'string' | 'number' | 'word' | 'ref' | 'param' | 'op' | 'eof'
  /** string: 解码后的值；number: 数值；word/ref/param: 原文（ref/param 不含前导 @/$）；op: 运算符 */
  value: string | number
}

const OP_CHARS = new Set(['=', '!', '<', '>', '+', '-', '*', '/', '(', ')', ',', ';', '|', '%', '&'])

function isIdentStart(ch: string): boolean {
  return /[A-Za-z_一-鿿]/.test(ch)
}

function isIdentPart(ch: string): boolean {
  return /[A-Za-z0-9_一-鿿]/.test(ch)
}

/** 读取点号链：`Item.0010.Value` 或 `Param.deptCode`，段为标识符字符（可含中文） */
function readDotted(src: string, pos: number): { text: string; pos: number } {
  const start = pos
  while (pos < src.length && isIdentPart(src[pos])) pos++
  while (pos < src.length && src[pos] === '.') {
    const save = pos
    pos++
    if (pos < src.length && isIdentPart(src[pos])) {
      while (pos < src.length && isIdentPart(src[pos])) pos++
    } else {
      pos = save
      break
    }
  }
  return { text: src.slice(start, pos), pos }
}

export function tokenize(src: string): Token[] {
  const tokens: Token[] = []
  let pos = 0
  const n = src.length

  while (pos < n) {
    const ch = src[pos]

    // 空白
    if (/\s/.test(ch)) {
      pos++
      continue
    }

    // -- 行注释
    if (ch === '-' && src[pos + 1] === '-') {
      pos += 2
      while (pos < n && src[pos] !== '\n') pos++
      continue
    }

    // /* */ 块注释
    if (ch === '/' && src[pos + 1] === '*') {
      pos += 2
      while (pos < n - 1 && !(src[pos] === '*' && src[pos + 1] === '/')) pos++
      pos = Math.min(pos + 2, n)
      continue
    }

    // 字符串：单引号包围，'' 转义为单引号
    if (ch === "'") {
      let value = ''
      let closed = false
      pos++
      while (pos < n) {
        if (src[pos] === "'" && src[pos + 1] === "'") {
          value += "'"
          pos += 2
        } else if (src[pos] === "'") {
          pos++
          closed = true
          break
        } else {
          value += src[pos]
          pos++
        }
      }
      // 未闭合字符串：容忍处理，把剩余内容当作字符串
      tokens.push({ type: 'string', value })
      if (!closed) break
      continue
    }

    // 数字
    if (/[0-9]/.test(ch)) {
      const start = pos
      while (pos < n && /[0-9]/.test(src[pos])) pos++
      if (src[pos] === '.' && /[0-9]/.test(src[pos + 1] ?? '')) {
        pos++
        while (pos < n && /[0-9]/.test(src[pos])) pos++
      }
      tokens.push({ type: 'number', value: Number(src.slice(start, pos)) })
      continue
    }

    // 引用：@Item.0010.Value / @VTALS.体温
    if (ch === '@') {
      pos++
      const { text, pos: next } = readDotted(src, pos)
      if (!text) {
        // 孤立 @：跳过
        pos++
        continue
      }
      tokens.push({ type: 'ref', value: text })
      pos = next
      continue
    }

    // 参数/内置函数：$Param.deptCode / $now / $calcBMI
    if (ch === '$') {
      pos++
      const { text, pos: next } = readDotted(src, pos)
      if (!text) {
        pos++
        continue
      }
      tokens.push({ type: 'param', value: text })
      pos = next
      continue
    }

    // 标识符/关键字（含 table.column 点号链，避免 `.` 被跳过导致语义改写）
    if (isIdentStart(ch)) {
      const { text, pos: next } = readDotted(src, pos)
      tokens.push({ type: 'word', value: text })
      pos = next
      continue
    }

    // 双字符运算符
    const two = src.slice(pos, pos + 2)
    if (
      two === '!=' ||
      two === '<>' ||
      two === '<=' ||
      two === '>=' ||
      two === '||' ||
      two === '<<' ||
      two === '>>'
    ) {
      tokens.push({ type: 'op', value: two })
      pos += 2
      continue
    }

    // 单字符运算符/标点（丢弃尾部 ;）
    if (OP_CHARS.has(ch)) {
      if (ch !== ';') tokens.push({ type: 'op', value: ch })
      pos++
      continue
    }

    // 未知字符：跳过
    pos++
  }

  tokens.push({ type: 'eof', value: '' })
  return tokens
}
