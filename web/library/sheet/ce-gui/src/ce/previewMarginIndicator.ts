/**
 * 页边距 L 角标（CE marginIndicator）呈现策略：
 * 填写态保留（编辑辅助）；预览/只读/打印态透明隐藏，避免只读文书残留编辑角标。
 * 返回 undefined 表示不覆盖宿主/默认配置。
 */
export function previewMarginIndicatorColor(preview: boolean): string | undefined {
  return preview ? 'transparent' : undefined
}