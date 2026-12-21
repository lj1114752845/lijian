package com.ljq.nursing.modules.bedside.application

/**
 * 用药执行形态（写入床旁作业 `payload.medExecMode`）。
 * 只认途径码院级映射；禁止用药名推断。
 */
object MedExecModes {
	const val ORAL = "ORAL"
	const val INJECT = "INJECT"
	const val INFUSION = "INFUSION"

	val ALL = setOf(ORAL, INJECT, INFUSION)

	fun normalize(raw: String?): String? {
		val v = raw?.trim()?.uppercase().orEmpty()
		if (v.isEmpty()) return null
		return if (v in ALL) v else null
	}

	fun displayName(mode: String?): String = when (normalize(mode)) {
		ORAL -> "口服"
		INJECT -> "注射"
		INFUSION -> "输液"
		else -> "—"
	}
}
