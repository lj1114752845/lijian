package com.ljq.nursing.modules.qc.domain

/** 率单位（与 lmn_qc_kpi_indicator.unit_code / value.unit 一致）。 */
enum class QcKpiUnit(val code: String, val label: String) {
	PER_MILL("PER_MILL", "‰"),
	PERCENT("PERCENT", "%"),
	COUNT("COUNT", "件"),
	;

	companion object {
		fun fromCode(raw: String?): QcKpiUnit? =
			entries.find { it.code.equals(raw?.trim(), ignoreCase = true) }
	}
}

enum class QcKpiPeriodStatus(val code: String, val label: String) {
	DRAFT("DRAFT", "草稿"),
	CONFIRMED("CONFIRMED", "已确认"),
	;

	companion object {
		fun fromCode(raw: String?): QcKpiPeriodStatus? =
			entries.find { it.code.equals(raw?.trim(), ignoreCase = true) }
	}
}

/** 核算周期粒度。 */
enum class QcKpiPeriodType(val code: String, val label: String) {
	WEEK("WEEK", "按周"),
	MONTH("MONTH", "按月"),
	QUARTER("QUARTER", "按季"),
	YEAR("YEAR", "按年"),
	;

	companion object {
		fun fromCode(raw: String?): QcKpiPeriodType? =
			entries.find { it.code.equals(raw?.trim(), ignoreCase = true) }
	}
}

enum class QcKpiValueSource(val code: String, val label: String) {
	AUTO("AUTO", "系统核算"),
	MANUAL("MANUAL", "手工录入"),
	MIXED("MIXED", "手工调整"),
	;

	companion object {
		fun fromCode(raw: String?): QcKpiValueSource? =
			entries.find { it.code.equals(raw?.trim(), ignoreCase = true) }
	}
}

/** 单指标核算状态。 */
enum class QcKpiCalcStatus(val code: String) {
	OK("OK"),
	FAILED("FAILED"),
	NO_DENOM("NO_DENOM"),
	;

	companion object {
		fun fromCode(raw: String?): QcKpiCalcStatus? =
			entries.find { it.code.equals(raw?.trim(), ignoreCase = true) }
	}
}

/** 告警方向：相对目标。 */
enum class QcKpiDirection(val code: String) {
	DOWN("DOWN"),
	UP("UP"),
	;

	companion object {
		fun fromCode(raw: String?): QcKpiDirection =
			entries.find { it.code.equals(raw?.trim(), ignoreCase = true) } ?: DOWN
	}
}
