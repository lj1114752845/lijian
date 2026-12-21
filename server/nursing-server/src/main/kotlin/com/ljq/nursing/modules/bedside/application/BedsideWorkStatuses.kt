package com.ljq.nursing.modules.bedside.application

import com.ljq.nursing.common.status.WorkStatus

/**
 * 床旁作业状态（`lmn_bedside_work.status`）= 作业结论码，值全部来自 [WorkStatus]。
 * 本对象只是床旁域的**别名**，不另立码；新增状态一律先改 [WorkStatus]。
 *
 * 只有两类值：
 *  - [PENDING]（-1）未完成：一步没做、做到中间、输注中，全靠 `current_action` 与
 *    `payload.infusionPhase` / `started_at` 表达进度，status 不变；
 *  - 终态：末步执行成功由 [BedsideStepService] 统一附加 [DONE]，
 *    HIS 停嘱/作废改写为 [CANCELLED] / [VOIDED] / [DONE_CANCELLED]。
 *
 * 列表筛选只认桶名（`PENDING` / `DONE` / `CANCELLED` / `ALL`），不按作业类型拼状态集合。
 * 床旁不存在 `OPEN` / `INFUSING` / `COMPLETED` / `ENDED` 这些历史态。
 */
object BedsideWorkStatuses {
	const val PENDING = WorkStatus.PENDING
	const val DONE = WorkStatus.DONE
	const val CANCELLED = WorkStatus.CANCELLED

	/** 执行中作废：已开工（如输注中）后被 HIS 停嘱/作废。 */
	const val VOIDED = WorkStatus.VOIDED

	/** 已执行作废：走完流程后又被 HIS 作废/停嘱，保留完成痕迹。 */
	const val DONE_CANCELLED = WorkStatus.DONE_CANCELLED

	const val BUCKET_PENDING = WorkStatus.BUCKET_PENDING

	fun isPending(status: Int?): Boolean = WorkStatus.isPending(status)

	fun isDoneLike(status: Int?): Boolean = WorkStatus.isDoneLike(status)

	fun isTerminal(status: Int?): Boolean = WorkStatus.isTerminal(status)

	/** 仍可执行：只有未完成态可继续走步骤。 */
	fun canExecute(status: Int?): Boolean = WorkStatus.isPending(status)
}
