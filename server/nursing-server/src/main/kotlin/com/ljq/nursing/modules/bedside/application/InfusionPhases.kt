package com.ljq.nursing.modules.bedside.application

/**
 * 输液/泵过程态（写入 `payload.infusionPhase`，仅 `medExecMode=INFUSION`）。
 * 待开始 → 进行中 → 已结束；结束后作业再落 DONE。
 */
object InfusionPhases {
	const val PENDING_START = "PENDING_START"
	const val INFUSING = "INFUSING"
	const val ENDED = "ENDED"

	val ALL = setOf(PENDING_START, INFUSING, ENDED)

	fun normalize(raw: String?): String? {
		val v = raw?.trim()?.uppercase().orEmpty()
		if (v.isEmpty()) return null
		return if (v in ALL) v else null
	}

	fun displayName(phase: String?): String = when (normalize(phase)) {
		PENDING_START -> "待开始"
		INFUSING -> "进行中"
		ENDED -> "已结束"
		else -> "—"
	}

	/** 列表角标：进行中优先；待开始也可筛。 */
	fun isInProgress(phase: String?): Boolean = normalize(phase) == INFUSING
}
