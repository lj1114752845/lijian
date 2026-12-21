/**
 * 未保存草稿离开守卫：路由离开时弹确认（取消则留下），刷新/关闭页面前 beforeunload 提示。
 * confirm 由页面注入（复用各页 dialog.warning 的 Promise 化确认），本层不直接弹 UI。
 * dirty 用函数按需取值：表格/文书引擎的脏标记非响应式，computed 会取到过期值。
 */
import { onUnmounted } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'

export function useDirtyLeaveGuard(deps: {
  dirty: () => boolean
  confirm: (message: string) => Promise<boolean>
  message?: string
}) {
  const text = deps.message ?? '存在未保存内容，离开后将丢失。确定离开？'

  onBeforeRouteLeave(() => (deps.dirty() ? deps.confirm(text) : true))

  function onBeforeUnload(e: BeforeUnloadEvent) {
    if (!deps.dirty()) return
    e.preventDefault()
    e.returnValue = ''
  }
  window.addEventListener('beforeunload', onBeforeUnload)
  onUnmounted(() => window.removeEventListener('beforeunload', onBeforeUnload))
}