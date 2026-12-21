package com.ljq.nursing.modules.qc.domain

/**
 * 高危风险个案：认定 → 在监 → 转归。
 * 风险码对齐元数据 RISK_TAG 临床项（跌倒/压疮/导管等）。
 */
enum class QcRiskCaseStatus(val code: String, val label: String) {
	ACTIVE("ACTIVE", "在监"),
	CLEARED("CLEARED", "转归"),
	CANCELLED("CANCELLED", "取消"),
	;

	companion object {
		fun fromCode(raw: String?): QcRiskCaseStatus? {
			val v = raw?.trim()?.uppercase().orEmpty()
			if (v.isEmpty()) return null
			return entries.find { it.code == v }
		}
	}
}

enum class QcRiskLevel(val code: String, val label: String) {
	HIGH("HIGH", "高危"),
	MEDIUM("MEDIUM", "中危"),
	;

	companion object {
		fun fromCode(raw: String?): QcRiskLevel? {
			val v = raw?.trim()?.uppercase().orEmpty()
			if (v.isEmpty()) return null
			return entries.find { it.code == v }
		}

		fun require(raw: String?): QcRiskLevel =
			fromCode(raw) ?: throw IllegalArgumentException("风险等级无效")
	}
}

enum class QcRiskSource(val code: String, val label: String) {
	RULE("RULE", "规则打标"),
	MANUAL("MANUAL", "手工认定"),
	ASSESS("ASSESS", "评估"),
	;

	companion object {
		fun fromCode(raw: String?): QcRiskSource? {
			val v = raw?.trim()?.uppercase().orEmpty()
			if (v.isEmpty()) return null
			return entries.find { it.code == v }
		}
	}
}

enum class QcRiskClearReason(val code: String, val label: String) {
	REASSESS_LOW("REASSESS_LOW", "复评降级"),
	/** 仅 HIS 出院自动转归写入；人工转归不可选 */
	DISCHARGE("DISCHARGE", "出院"),
	/** 历史展示保留；转科不转归，人工不可选 */
	TRANSFER("TRANSFER", "转科/转院"),
	MANUAL("MANUAL", "人工转归"),
	OTHER("OTHER", "其他"),
	;

	companion object {
		fun fromCode(raw: String?): QcRiskClearReason? {
			val v = raw?.trim()?.uppercase().orEmpty()
			if (v.isEmpty()) return null
			return entries.find { it.code == v }
		}

		/** 详情「转归」可选：不含出院（自动）/ 转科（不改变在监）。 */
		fun manualCodes(): Set<String> =
			setOf(REASSESS_LOW.code, MANUAL.code, OTHER.code)
	}
}

enum class QcRiskMeasureSource(val code: String, val label: String) {
	CUSTOM("CUSTOM", "自定义"),
	CARE_TPL("CARE_TPL", "护理模板"),
	;

	companion object {
		fun fromCode(raw: String?): QcRiskMeasureSource? {
			val v = raw?.trim()?.uppercase().orEmpty()
			if (v.isEmpty()) return null
			return entries.find { it.code == v }
		}
	}
}

/** 高危入册范围：元数据 RISK_TAG.reserved2=QC（见 CareRiskTagCatalog.isQcRisk）。 */
