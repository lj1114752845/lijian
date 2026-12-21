package com.ljq.nursing.modules.metadata.domain

/** 元数据 category 常量（与维护页 / lookups 一致）。 */
object MetadataCategories {
	const val RISK_TAG = "RISK_TAG"
	/** 不良事件类型；启用项供立案校验与下拉。 */
	const val ADVERSE_EVENT_TYPE = "ADVERSE_EVENT_TYPE"
}

/**
 * `RISK_TAG.reserved2`：`QC` = 打标后可进质控高危台账；空 = 仅床卡/业务标。
 * 大小写不敏感；可带可选全称后缀 `QC:跌倒`（冒号后为高危个案 risk_name）。
 */
object RiskTagQcFlags {
	const val QC = "QC"

	fun isQc(reserved2: String?): Boolean {
		val raw = reserved2?.trim().orEmpty()
		if (raw.isEmpty()) return false
		val head = raw.substringBefore(':').trim()
		return head.equals(QC, ignoreCase = true)
	}

	/** 冒号后全称；无则 null（调用方回落 name / unit）。 */
	fun fullNameSuffix(reserved2: String?): String? {
		val raw = reserved2?.trim().orEmpty()
		val i = raw.indexOf(':')
		if (i < 0) return null
		return raw.substring(i + 1).trim().ifBlank { null }
	}
}
