package com.ljq.nursing.modules.qc.application

/**
 * 高危风险码 → 可追加的护理措施模板。
 * 临床评估开包仍走 care_rule；此处仅供质控在监「加码」勾选同源措施。
 */
object QcRiskCareTplCodes {
	fun tplCodesFor(riskCode: String): List<String> =
		when (riskCode.trim().uppercase()) {
			"FALL" -> listOf("FALL_CARE")
			"BED_FALL" -> listOf("BEDFALL_CARE")
			"PRESSURE" -> listOf("PI_CARE")
			"PIPE" -> listOf("TUBE_CARE")
			"RESTRAINT" -> listOf("RESTRAINT_CARE")
			"VTE" -> listOf("VTE_CARE")
			"NUTRITION" -> listOf("NUT_CARE")
			"PAIN" -> listOf("PAIN_CARE")
			else -> emptyList()
		}
}
