package com.ljq.nursing.modules.transfusion.application

import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.transfusion.infra.BloodBagJdbcRepository.BagRow
import java.time.Instant

/**
 * 血袋执行：结论码（落库）+ 环节（时间戳推导），与床旁执行同构。
 *
 * `lmn_blood_bag.status` 只存结论码：
 *  -1 未走完 / 1 末步完成 / 2 未执行取消（HIS 停嘱，尚未开始输注）/ 3 执行中作废（输注中被终止）。
 *
 * 「走到哪一步」不落库：配置随时可改（增删步骤、停用核血），
 * 而四个时间戳只会被写一次，所以环节一律由时间戳推导（[stage]）：
 * ```
 * returned_at → RETURNED 已回收；ended_at → ENDED 已结束；
 * started_at  → STARTED  输注中；received_at → RECEIVED 已核收；都没有 → ISSUED 已发血
 * ```
 * 取消/作废的血袋同样能推出「停在哪一环节」，界面照样能显示，不需另存字段。
 * **销毁不是状态**：DESTROY 只在末步结束时把结论码置 1，环节仍是已回收（与改造前一致）。
 */
object BloodBagStatuses {
	const val PENDING = WorkStatus.PENDING
	const val DONE = WorkStatus.DONE
	const val CANCELLED = WorkStatus.CANCELLED
	const val VOIDED = WorkStatus.VOIDED

	const val STAGE_ISSUED = "ISSUED"
	const val STAGE_RECEIVED = "RECEIVED"
	const val STAGE_STARTED = "STARTED"
	const val STAGE_ENDED = "ENDED"
	const val STAGE_RETURNED = "RETURNED"

	val STAGES = listOf(STAGE_ISSUED, STAGE_RECEIVED, STAGE_STARTED, STAGE_ENDED, STAGE_RETURNED)

	/** 环节（不落库）：空值按已发血处理。 */
	fun stage(
		receivedAt: Instant?,
		startedAt: Instant?,
		endedAt: Instant?,
		returnedAt: Instant?,
	): String = when {
		returnedAt != null -> STAGE_RETURNED
		endedAt != null -> STAGE_ENDED
		startedAt != null -> STAGE_STARTED
		receivedAt != null -> STAGE_RECEIVED
		else -> STAGE_ISSUED
	}

	fun normalizeStage(raw: String?): String? {
		val v = raw?.trim()?.uppercase().orEmpty()
		return if (v in STAGES) v else null
	}

	/** 异常/日志文案用的环节名；界面文案仍由前端维护。 */
	fun stageName(stage: String?): String = when (normalizeStage(stage)) {
		STAGE_ISSUED -> "已发血"
		STAGE_RECEIVED -> "已核收"
		STAGE_STARTED -> "输注中"
		STAGE_ENDED -> "已结束"
		STAGE_RETURNED -> "已回收"
		else -> "未知环节"
	}

	/** 异常文案里的「血袋现状」：有结论先说结论，否则说环节。 */
	fun stateText(status: Int, stage: String): String =
		if (status == PENDING) stageName(stage) else WorkStatus.displayName(status)

	/** 可核收：还没核收、也还没开始（HIS 直推任务可直接开始）。 */
	fun canReceive(bag: BagRow): Boolean =
		bag.pending && bag.receivedAt == null && bag.startedAt == null

	/** 可开始：未走完且从未开始过；发血核对不是开始的前置。 */
	fun canStart(bag: BagRow): Boolean = bag.pending && bag.startedAt == null

	/** 可做开始后观察/巡视：已开始且未结束。 */
	fun canObserve(bag: BagRow): Boolean = bag.pending && bag.startedAt != null && bag.endedAt == null

	/** 可结束：与观察同一前置（已开始、未结束）。 */
	fun canEnd(bag: BagRow): Boolean = canObserve(bag)

	/** 可回收：已结束未回收；未输注过的袋（发血/核收）可直接退回。 */
	fun canRecycle(bag: BagRow): Boolean =
		bag.pending && bag.returnedAt == null && (bag.startedAt == null || bag.endedAt != null)

	/** 已结束且未回收：结束后观察/结束后巡视等「结束之后」步骤的前置。 */
	fun canPostEnd(bag: BagRow): Boolean = bag.pending && bag.endedAt != null && bag.returnedAt == null

	/** 可填输血记录：输注结束（回收后可补记）。 */
	fun canRecord(bag: BagRow): Boolean = bag.endedAt != null || bag.returnedAt != null

	/** 已终止（取消/作废/已完成）：不得再执行主链步骤并回写 HIS。 */
	fun isTerminal(bag: BagRow): Boolean = !bag.pending
}
