/**
 * 大屏富文本预览消毒：去掉脚本/嵌入与事件属性，保留 wangEditor 常用排版标签。
 * 不引入 DOMPurify 依赖，避免大屏包体膨胀。
 */
const DROP_TAGS = new Set([
  'SCRIPT',
  'IFRAME',
  'OBJECT',
  'EMBED',
  'LINK',
  'META',
  'BASE',
  'FORM',
  'INPUT',
  'BUTTON',
  'TEXTAREA',
  'SELECT',
  'SVG',
  'MATH',
])

export function sanitizeRichHtml(html: string): string {
  const raw = (html ?? '').trim()
  if (!raw) return ''
  if (typeof DOMParser === 'undefined') {
    return raw.replace(/<script[\s\S]*?>[\s\S]*?<\/script>/gi, '')
  }
  const doc = new DOMParser().parseFromString(raw, 'text/html')
  const walk = (root: ParentNode) => {
    const nodes = Array.from(root.childNodes)
    for (const node of nodes) {
      if (node.nodeType === Node.ELEMENT_NODE) {
        const el = node as Element
        if (DROP_TAGS.has(el.tagName)) {
          el.remove()
          continue
        }
        for (const attr of Array.from(el.attributes)) {
          const name = attr.name.toLowerCase()
          // 剥除全部 C0 控制字符与空格（含 \t\n\r），防止 java\tscript: 之类内嵌空白绕过前缀比对
          const value = attr.value.replace(/[\u0000-\u0020]/g, '').toLowerCase()
          if (name.startsWith('on') || name === 'srcdoc') {
            el.removeAttribute(attr.name)
            continue
          }
          if (
            (name === 'href' || name === 'src' || name === 'xlink:href') &&
            (value.startsWith('javascript:') || value.startsWith('data:text/html'))
          ) {
            el.removeAttribute(attr.name)
          }
        }
        walk(el)
      }
    }
  }
  walk(doc.body)
  return doc.body.innerHTML
}
