package com.ljq.nursing.modules.metadata.domain

/**
 * 就诊 `danger_level` 标准码。
 *
 * 内部只存 [DANGER] / [SERIOUS]；无危重存 NULL，不存「普通/NONE/0」。
 * HIS 各厂家的别名换算由 his-adapter 入站负责，护理侧不再猜中文别名。
 */
object DangerLevelCodes {
	const val DANGER = "DANGER"
	const val SERIOUS = "SERIOUS"

	private val CANONICAL = setOf(DANGER, SERIOUS)

	/** HIS 显式「无危重」取值；adapter 漏映射时的兜底，正常报文应已归一为空。 */
	private val EXPLICIT_NONE = setOf("NONE", "普通", "无", "正常", "0")

	/** 现行码原样返回（大小写不敏感）；空或非法 → null。 */
	fun canonicalOrNull(raw: String?): String? {
		val s = raw?.trim()?.uppercase().orEmpty()
		if (s.isEmpty()) return null
		return if (s in CANONICAL) s else null
	}

	/**
	 * 是否**显式**声明「无危重」：空串/空值，或 [EXPLICIT_NONE] 中的取值。
	 * 未识别值（新厂家码、脏数据）返回 false —— 调用方应保留原值而不是清标。
	 */
	fun isExplicitNone(raw: String?): Boolean =
		raw.isNullOrBlank() || raw.trim().uppercase() in EXPLICIT_NONE

	fun isDanger(raw: String?): Boolean = canonicalOrNull(raw) != null

	/** 展示名；非危重返回 null */
	fun label(raw: String?): String? = when (canonicalOrNull(raw)) {
		DANGER -> "病危"
		SERIOUS -> "病重"
		else -> null
	}
}
