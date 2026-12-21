/**
 * 纸面预览抽屉门控：抽屉先出+加载动画，重活（快照导出/CE 构造）推迟到首帧绘制后，
 * CE 同步构造会阻塞主线程数秒（NOSIE 等大量控件版式），不能让它在抽屉动画绘制前执行。
 */

/** 抽屉打开、快照就绪且不在加载中才挂载 CE；spin 由 CE ready 事件关闭 */
export function canMountPrintPreview(
  hasConfig: boolean,
  drawerOpen: boolean,
  loading: boolean,
): boolean {
  return hasConfig && drawerOpen && !loading
}

/** 让出主线程：等抽屉滑入动画首帧绘制完成后再开始重活（CSS 动画走合成器，阻塞时仍可转） */
export function deferToNextPaint(ms = 180): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

/** 快照准备期（loading）连点预览须忽略：两次异步交错会把旧快照盖上新版式 */
export function shouldSkipPreviewOpen(loading: boolean): boolean {
  return loading
}