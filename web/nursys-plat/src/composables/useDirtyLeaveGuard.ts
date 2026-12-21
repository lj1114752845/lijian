import { onBeforeUnmount, onMounted, watch, type Ref } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import { useDialog } from 'naive-ui'

type DialogApi = ReturnType<typeof useDialog>

/** 与 SheetPreviewDesigner 的 confirm 同款：dialog.warning 包 Promise，取消/关闭均视为 false */
function confirmDiscard(dialog: DialogApi, content: string, positiveText: string): Promise<boolean> {
  return new Promise((resolve) => {
    dialog.warning({
      title: '未保存的修改',
      content,
      positiveText,
      negativeText: '取消',
      maskClosable: false,
      onPositiveClick: () => resolve(true),
      onNegativeClick: () => resolve(false),
      onClose: () => resolve(false),
    })
  })
}

/**
 * 离页守卫：路由离开前 dirty 确认 + 浏览器 beforeunload 提示，监听成对释放。
 * 须在页面 setup（或 setup 期调用的 composable）内同步调用。
 */
export function useDirtyLeaveGuard(dirty: Ref<boolean>) {
  const dialog = useDialog()

  onBeforeRouteLeave(() => {
    if (!dirty.value) return true
    return confirmDiscard(dialog, '当前页面有未保存的修改，离开后将丢失。确认离开？', '离开')
  })

  function onBeforeUnload(e: BeforeUnloadEvent) {
    if (!dirty.value) return
    e.preventDefault()
    e.returnValue = ''
  }

  onMounted(() => window.addEventListener('beforeunload', onBeforeUnload))
  onBeforeUnmount(() => window.removeEventListener('beforeunload', onBeforeUnload))
}

/**
 * 布局编辑页目标切换守卫：dirty 时先确认再加载新目标；
 * 取消则回滚选择器到旧值（回滚会再触发一轮 watch，用标记跳过，避免二次弹窗）。
 */
export function useDirtyTargetSwitch(params: {
  targetKey: Ref<string>
  dirty: Ref<boolean>
  loadTarget: (key: string) => Promise<void>
}) {
  const { targetKey, dirty, loadTarget } = params
  const dialog = useDialog()
  let reverting = false

  watch(targetKey, (key, oldKey) => {
    if (reverting) {
      reverting = false
      return
    }
    if (!dirty.value) {
      void loadTarget(key)
      return
    }
    void confirmDiscard(dialog, '当前布局有未保存修改，切换配置目标后将丢失。确认切换？', '切换').then(
      (ok) => {
        if (ok) {
          void loadTarget(key)
        } else {
          reverting = true
          targetKey.value = oldKey
        }
      },
    )
  })
}