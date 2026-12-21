package com.ljq.nursing.modules.metadata.domain

/**
 * 就诊 `nurse_level` ↔ 元数据 `NURSE_LEVEL.code`。
 * **只认现行码** SPECIAL|I|II|III。HIS 杂码须在 his-adapter 入站时转换，护理不再猜别名。
 */
object NurseLevelCodes {
	private val CANONICAL = setOf("SPECIAL", "I", "II", "III")

	/** 现行码原样返回；空或非法 → null。 */
	fun canonicalOrNull(raw: String?): String? {
		val s = raw?.trim()?.uppercase().orEmpty()
		if (s.isEmpty()) return null
		return if (s in CANONICAL) s else null
	}
}
