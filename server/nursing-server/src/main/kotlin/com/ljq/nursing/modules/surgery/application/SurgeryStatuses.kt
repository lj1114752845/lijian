package com.ljq.nursing.modules.surgery.application

import com.ljq.nursing.common.status.WorkStatus

/**
 * 手术台账：结论码（落库）+ 环节（护理契约标准码）。
 *
 * `lmn_surgery.status` 只存结论码：`-1` 未结束（已排期 / 手术中）/ `1` 已完成 / `2` 已取消。
 * **「手术中」不占状态码**：HIS 说 IN_PROGRESS 时写 `actual_start_time`，
 * 说 COMPLETED 时补 `actual_end_time`，环节一律由这两个时间戳推导——
 * 与床旁执行、输血血袋同一套思路，状态只回答「有没有结论」。
 *
 * 护理只认标准码；厂家别名由 adapter 归一后再入站。
 */
object SurgeryStatuses {
	const val PENDING = WorkStatus.PENDING
	const val DONE = WorkStatus.DONE
	const val CANCELLED = WorkStatus.CANCELLED

	/** 环节：由标准 status 决定落哪个结论码与补哪个时间戳。 */
	enum class Phase { SCHEDULED, IN_PROGRESS, COMPLETED, CANCELLED }

	/** 标准码 → 环节；未知码在入站前用 [isKnown] 拦截，此处兜底已排期仅防空值。 */
	fun phaseOf(raw: String?): Phase = when (raw?.trim()?.uppercase()) {
		"CANCELLED" -> Phase.CANCELLED
		"COMPLETED" -> Phase.COMPLETED
		"IN_PROGRESS" -> Phase.IN_PROGRESS
		else -> Phase.SCHEDULED
	}

	fun codeOf(phase: Phase): Int = when (phase) {
		Phase.CANCELLED -> CANCELLED
		Phase.COMPLETED -> DONE
		Phase.SCHEDULED, Phase.IN_PROGRESS -> PENDING
	}

	/** 护理契约标准码。空值视为未提供，允许按默认已排期处理。 */
	private val KNOWN_RAW = setOf(
		"SCHEDULED",
		"CANCELLED",
		"COMPLETED",
		"IN_PROGRESS",
	)

	/**
	 * 校验入站标准状态是否可识别。
	 * 非空但未知必须拒绝，否则 [phaseOf] 会误兜底为已排期。
	 */
	fun isKnown(raw: String?): Boolean {
		val v = raw?.trim()?.uppercase().orEmpty()
		return v.isEmpty() || v in KNOWN_RAW
	}

	/** 未结束：床卡术标、术前准备措施、今日手术都以此为准。 */
	fun isOpen(status: Int?): Boolean = status == PENDING
}
