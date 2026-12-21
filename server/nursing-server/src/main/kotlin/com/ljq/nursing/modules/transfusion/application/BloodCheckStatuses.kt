package com.ljq.nursing.modules.transfusion.application

import com.ljq.nursing.common.status.WorkStatus

/**
 * 输血核对（核收 / 床旁双人核对）结论码，直接复用 [WorkStatus]：
 * `lmn_blood_check.status`
 * ```
 * -1 待核对 / 1 已核对通过 / 5 核对未通过（FAILED，仍可重做）/ 2 已取消
 * ```
 * 核对结论的细节（PASS / FAIL、失败原因）留在 `result` / `remark`，状态只表示有没有结论。
 * 未通过不是终态：护士可重新扫码核对，所以 [canComplete] 放行 -1 与 5。
 */
object BloodCheckStatuses {
	const val PENDING = WorkStatus.PENDING
	const val DONE = WorkStatus.DONE
	/** 核对失败/跳过（WorkStatus）；与输血事件出站终态 LOCAL 无关。 */
	const val SKIPPED = WorkStatus.SKIPPED
	const val CANCELLED = WorkStatus.CANCELLED

	val ALL = setOf(PENDING, DONE, SKIPPED, CANCELLED)

	fun isOpen(status: Int?): Boolean = status == PENDING

	fun isDone(status: Int?): Boolean = status == DONE

	/** 核对未通过（可重做）。 */
	fun isFailed(status: Int?): Boolean = status == SKIPPED

	/** 待核对或上次未通过：都可以再次提交核对。 */
	fun canComplete(status: Int?): Boolean = status == PENDING || status == SKIPPED
}
