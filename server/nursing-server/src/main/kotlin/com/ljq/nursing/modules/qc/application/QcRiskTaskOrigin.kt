package com.ljq.nursing.modules.qc.application

/**
 * 高危加码推入护理任务的来源约定（不增表列）。
 * - 一次性/自定义：`source_type=RISK_MEASURE`，`source_ref_id=measureId`
 * - 开到护理计划后的巡视：`source_type` 仍可为 CARE_RULE，payload 带 qcOrigin / risk*
 */
object QcRiskTaskOrigin {
	/** applySelectedMeasures / care_item.source_rule_code */
	const val RULE_CODE = "QC_RISK_APPEND"

	const val PAYLOAD_QC_ORIGIN = "qcOrigin"
	const val PAYLOAD_CASE_ID = "riskCaseId"
	const val PAYLOAD_CASE_NO = "caseNo"
	const val PAYLOAD_RISK_CODE = "riskCode"
	const val PAYLOAD_RISK_NAME = "riskName"
	const val PAYLOAD_MEASURE_ID = "measureId"
}
