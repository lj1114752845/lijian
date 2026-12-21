package com.ljq.nursing.modules.qc.domain

/** 不良事件类型码表见元数据 ADVERSE_EVENT_TYPE（[com.ljq.nursing.modules.qc.application.AdverseEventTypeCatalog]）。 */

enum class AdverseEventSeverity(val code: String, val label: String) {
	I("I", "I级警告"),
	II("II", "II级不良后果"),
	III("III", "III级未造成后果"),
	IV("IV", "IV级隐患"),
	;

	companion object {
		fun fromCode(raw: String): AdverseEventSeverity? =
			entries.firstOrNull { it.code.equals(raw.trim(), ignoreCase = true) }
	}
}

/** 已发生 vs 隐患（列表筛选；IV 级默认隐患） */
enum class AdverseOccurrenceKind(val code: String, val label: String) {
	HAPPENED("HAPPENED", "已发生"),
	HAZARD("HAZARD", "隐患"),
	;

	companion object {
		fun fromCode(raw: String): AdverseOccurrenceKind? =
			entries.firstOrNull { it.code.equals(raw.trim(), ignoreCase = true) }

		fun defaultForSeverity(severity: AdverseEventSeverity): AdverseOccurrenceKind =
			if (severity == AdverseEventSeverity.IV) HAZARD else HAPPENED
	}
}

enum class AdverseEventStatus(val code: String, val label: String) {
	DRAFT("DRAFT", "草稿"),
	/** 已上报，待质控处理（原「已提交/审核中」合并）。 */
	SUBMITTED("SUBMITTED", "待处理"),
	RETURNED("RETURNED", "已退回"),
	ANALYZING("ANALYZING", "分析中"),
	/** 措施执行 + 效果结论（原「整改中/追踪中」合并）。 */
	IMPROVING("IMPROVING", "整改中"),
	CLOSED("CLOSED", "已结案"),
	;

	companion object {
		fun fromCode(raw: String): AdverseEventStatus? =
			entries.firstOrNull { it.code.equals(raw.trim(), ignoreCase = true) }

		/**
		 * 文书再归档不再覆盖正文：已进入分析及之后，以及已退回。
		 * 已退回不在原单上改报；需要再报时新填一份发生报告（新 source_record_id）。
		 */
		fun isLockedAfterAccept(status: AdverseEventStatus?): Boolean =
			status == RETURNED || status == ANALYZING || status == IMPROVING || status == CLOSED
	}
}

enum class AdverseResponsibility(val code: String, val label: String) {
	WARD("WARD", "病区"),
	PROCESS("PROCESS", "流程"),
	PERSON("PERSON", "个人"),
	MIXED("MIXED", "综合"),
	;

	companion object {
		fun fromCode(raw: String?): AdverseResponsibility? {
			if (raw.isNullOrBlank()) return null
			return entries.firstOrNull { it.code.equals(raw.trim(), ignoreCase = true) }
		}
	}
}

enum class AdverseFollowupResult(val code: String, val label: String) {
	EFFECTIVE("EFFECTIVE", "有效"),
	PARTIAL("PARTIAL", "部分有效"),
	INEFFECTIVE("INEFFECTIVE", "无效"),
	;

	companion object {
		fun fromCode(raw: String?): AdverseFollowupResult? {
			if (raw.isNullOrBlank()) return null
			return entries.firstOrNull { it.code.equals(raw.trim(), ignoreCase = true) }
		}
	}
}
