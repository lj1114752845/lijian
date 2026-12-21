package com.ljq.nursing.modules.orderexec.domain

/**
 * 医嘱长临标志：只认现行码 LONG / TEMP。
 * HIS 杂码须在 adapter 入站时转换，护理不再猜别名。
 */
object LongTempFlags {
	const val LONG = "LONG"
	const val TEMP = "TEMP"

	private val CANONICAL = setOf(LONG, TEMP)

	/** 现行码原样返回；空或非法 → null。 */
	fun canonicalOrNull(raw: String?): String? {
		val s = raw?.trim()?.uppercase().orEmpty()
		if (s.isEmpty()) return null
		return if (s in CANONICAL) s else null
	}
}
