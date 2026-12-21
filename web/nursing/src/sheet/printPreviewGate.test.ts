import { describe, expect, it } from 'vitest'
import { canMountPrintPreview, deferToNextPaint, shouldSkipPreviewOpen } from './printPreviewGate'

describe('纸面预览抽屉门控（修复：抽屉先出+加载动画，CE 就绪才关 spin）', () => {
	it('加载中或抽屉关闭时不挂载 CE（否则 CE 同步构造阻塞抽屉首帧）', () => {
		expect(canMountPrintPreview(true, false, true)).toBe(false)
		expect(canMountPrintPreview(true, true, false)).toBe(true)
		expect(canMountPrintPreview(true, true, true)).toBe(false)
		expect(canMountPrintPreview(false, true, false)).toBe(false)
	})

	it('快照准备期连点预览须忽略（防两次异步交错把旧快照盖上新版式）', () => {
		expect(shouldSkipPreviewOpen(true)).toBe(true)
		expect(shouldSkipPreviewOpen(false)).toBe(false)
	})

	it('deferToNextPaint 让出主线程一帧以上（抽屉动画先绘制再干重活）', async () => {
		const t0 = performance.now()
		await deferToNextPaint()
		expect(performance.now() - t0).toBeGreaterThanOrEqual(100)
	})
})