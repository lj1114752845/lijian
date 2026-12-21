/** 积木四周外边距（逻辑像素）；缺省 0，不读旧字段 */
export interface BlockMargin {
  top: number
  right: number
  bottom: number
  left: number
}

function clampPad(n: unknown): number {
  if (typeof n === 'number' && Number.isFinite(n) && n >= 0) return n
  return 0
}

export function resolveBlockMargin(
  props?: Record<string, unknown> | null,
): BlockMargin {
  return {
    top: clampPad(props?.marginTop),
    right: clampPad(props?.marginRight),
    bottom: clampPad(props?.marginBottom),
    left: clampPad(props?.marginLeft),
  }
}

/** 标题内容高：随字号；16 号时约等于原 LAYOUT.titleHeight(36) */
export function titleContentHeight(props?: Record<string, unknown> | null): number {
  const fontSize =
    typeof props?.fontSize === 'number' && Number.isFinite(props.fontSize)
      ? props.fontSize
      : 16
  return Math.ceil(fontSize + 20)
}

/** 标签行 / 水平容器内容高：取自身或子项最大字号 */
export function textRowContentHeight(
  node: { type: string; props?: Record<string, unknown> | null; children?: Array<{ type: string; props?: Record<string, unknown> | null }> },
): number {
  let maxFs = 12
  if (node.type === 'labelText') {
    const fs = node.props?.fontSize
    if (typeof fs === 'number' && Number.isFinite(fs)) maxFs = fs
  } else if (node.type === 'hstack') {
    for (const c of node.children ?? []) {
      if (c.type !== 'labelText') continue
      const fs = c.props?.fontSize
      if (typeof fs === 'number' && Number.isFinite(fs)) maxFs = Math.max(maxFs, fs)
    }
  }
  return Math.ceil(maxFs + 10)
}
