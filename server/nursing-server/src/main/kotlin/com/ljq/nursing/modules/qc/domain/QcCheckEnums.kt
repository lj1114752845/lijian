package com.ljq.nursing.modules.qc.domain

/** 检查表执行模式：决定条目角色默认与谁填证据。 */
enum class QcChecklistMode(val code: String, val label: String) {
	INSPECT("INSPECT", "检查"),
	SELF("SELF", "自查"),
	MIXED("MIXED", "检查与自查"),
	;

	companion object {
		fun fromCode(raw: String): QcChecklistMode? =
			entries.firstOrNull { it.code.equals(raw.trim(), ignoreCase = true) }
	}
}

/** 条目角色：检查项由执行人填；自查项下发病区任务。 */
enum class QcChecklistItemRole(val code: String, val label: String) {
	INSPECT("INSPECT", "检查项"),
	SELF("SELF", "自查项"),
	;

	companion object {
		fun fromCode(raw: String): QcChecklistItemRole? =
			entries.firstOrNull { it.code.equals(raw.trim(), ignoreCase = true) }
	}
}

enum class QcCheckPlanStatus(val code: String, val label: String) {
	PLANNED("PLANNED", "待执行"),
	IN_PROGRESS("IN_PROGRESS", "执行中"),
	/** 历史：打分提交且无问题直接完结；现行提交后一律 IMPROVING，无问题可再完成→CLOSED */
	DONE("DONE", "已完成"),
	/** 打分已提交后的整改阶段（可无问题直接完成检查） */
	IMPROVING("IMPROVING", "整改中"),
	/** 整改收口后检查完成 */
	CLOSED("CLOSED", "检查完成"),
	CANCELLED("CANCELLED", "已取消"),
	;

	companion object {
		fun fromCode(raw: String): QcCheckPlanStatus? =
			entries.firstOrNull { it.code.equals(raw.trim(), ignoreCase = true) }
	}
}

enum class QcCheckRecordStatus(val code: String, val label: String) {
	DRAFT("DRAFT", "草稿"),
	SUBMITTED("SUBMITTED", "已提交"),
	;

	companion object {
		fun fromCode(raw: String): QcCheckRecordStatus? =
			entries.firstOrNull { it.code.equals(raw.trim(), ignoreCase = true) }
	}
}

enum class QcCheckScoreResult(val code: String, val label: String) {
	PASS("PASS", "合格"),
	FAIL("FAIL", "不合格"),
	NA("NA", "不适用"),
	;

	companion object {
		fun fromCode(raw: String?): QcCheckScoreResult? {
			if (raw.isNullOrBlank()) return null
			return entries.firstOrNull { it.code.equals(raw.trim(), ignoreCase = true) }
		}
	}
}

enum class QcCheckIssueSeverity(val code: String, val label: String) {
	MINOR("MINOR", "一般"),
	MAJOR("MAJOR", "较重"),
	CRITICAL("CRITICAL", "严重"),
	;

	companion object {
		fun fromCode(raw: String): QcCheckIssueSeverity? =
			entries.firstOrNull { it.code.equals(raw.trim(), ignoreCase = true) }
	}
}

/** 检查整改效果追踪：仅有效 / 无效（无效打回责任人）。 */
enum class QcCheckIssueFollowupResult(val code: String, val label: String) {
	EFFECTIVE("EFFECTIVE", "有效"),
	INEFFECTIVE("INEFFECTIVE", "无效"),
	;

	companion object {
		fun fromCode(raw: String?): QcCheckIssueFollowupResult? {
			if (raw.isNullOrBlank()) return null
			return entries.firstOrNull { it.code.equals(raw.trim(), ignoreCase = true) }
		}
	}
}
