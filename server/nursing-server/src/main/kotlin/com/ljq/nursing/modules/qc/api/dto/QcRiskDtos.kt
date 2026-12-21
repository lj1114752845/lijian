package com.ljq.nursing.modules.qc.api.dto

data class ClearQcRiskCaseRequest(
	val clearReason: String = "MANUAL",
	val clearNote: String? = null,
)

/** 自定义一次性措施（不定时；可选完成日；可选证据要求）。 */
data class SaveQcRiskMeasureRequest(
	val content: String = "",
	val ownerEmpNo: String? = null,
	val ownerName: String? = null,
	val dueDate: String? = null,
	val sortOrder: Int? = null,
	/** 与质控同形；空=无需交证 */
	val evidenceReqs: List<AdverseEvidenceReqItem>? = null,
)

/** 从护理措施模板追加。 */
data class AppendQcRiskTplMeasureRequest(
	val tplCode: String = "",
	val itemCode: String = "",
	val ownerEmpNo: String? = null,
	val ownerName: String? = null,
)

/**
 * 完成高危措施：有 evidence_forms 时传 evidenceKey + evidenceData；无证据可不传。
 * doneNote 遗留字段，交证不以它为准。
 */
data class CompleteQcRiskMeasureRequest(
	val doneNote: String? = null,
	val evidenceKey: String? = null,
	val evidenceData: Map<String, Any?>? = null,
)

data class QcRiskMeasureCompleteVo(
	/** false=仅写入证据进度，措施仍 OPEN */
	val completed: Boolean = true,
)

data class QcRiskTplItemVo(
	val tplCode: String,
	val tplName: String?,
	val itemCode: String,
	val itemName: String,
	val freq: String?,
	val execType: String,
	/** true=ST/空频次，落高危一次性待办；false=定时，开到护理计划 */
	val oneShot: Boolean,
	/** 护理计划已生效，或高危台账仍有 OPEN，追加时应禁用 */
	val alreadyOpen: Boolean = false,
	/** 禁用原因：已开立 / 待办中 / 已达执行上限；可追加时为 null */
	val blockReason: String? = null,
	/** 模板项是否配置了完成证据（一次性 OPEN 会快照） */
	val hasEvidence: Boolean = false,
)

data class AppendQcRiskTplMeasureResultVo(
	val measureId: Long?,
	/** LEDGER=高危待办；CARE_PLAN=已开护理计划（台账记 DONE） */
	val mode: String,
	val message: String,
)

data class QcRiskMeasureVo(
	val id: Long,
	val caseId: Long,
	val content: String,
	val source: String,
	val sourceLabel: String,
	val tplCode: String?,
	val itemCode: String?,
	val freq: String?,
	val ownerEmpNo: String?,
	val ownerName: String?,
	val dueDate: String?,
	/** 结论码：-1 待完成 / 1 已完成 / 2 已取消。 */
	val status: Int,
	val statusLabel: String,
	val doneNote: String?,
	val evidenceForms: List<AdverseEvidenceFormVo> = emptyList(),
	val doneAt: String?,
	val doneBy: String?,
	val doneName: String?,
	val sortOrder: Int,
)

/**
 * 临床护理计划已开措施（评估默认 / 护士勾选 / 质控加码开到计划）。
 * [defaultMeasure]=模板 auto_exec；[executed]=已有完成类任务；仅非默认且未执行可 [canCancel]。
 */
data class QcRiskClinicalMeasureVo(
	val itemId: String,
	val planId: String,
	val tplCode: String,
	val tplName: String?,
	val itemCode: String,
	val itemName: String,
	val freq: String?,
	val status: Int,
	val statusLabel: String,
	val defaultMeasure: Boolean,
	val originLabel: String,
	val executed: Boolean,
	val doneTaskCount: Int,
	val startTime: String?,
	val stopTime: String?,
	val canCancel: Boolean,
)

data class QcRiskCaseVo(
	val id: Long,
	val caseNo: String,
	val riskCode: String,
	val riskName: String?,
	val riskLevel: String,
	val riskLevelLabel: String,
	val status: String,
	val statusLabel: String,
	val source: String,
	val sourceLabel: String,
	val cureNo: String,
	val wardCode: String?,
	val deptCode: String?,
	val patientName: String?,
	val bedNo: String?,
	val ownerEmpNo: String?,
	val ownerName: String?,
	val enrolledAt: String?,
	val clearedAt: String?,
	val clearReason: String?,
	val clearReasonLabel: String?,
	val clearNote: String?,
	val remark: String?,
	/** 转归后再入监次数；0=从未重开 */
	val reopenCount: Int = 0,
	val lastReopenedAt: String? = null,
	val openMeasureCount: Int = 0,
	val measures: List<QcRiskMeasureVo> = emptyList(),
	val clinicalMeasures: List<QcRiskClinicalMeasureVo> = emptyList(),
)

data class QcRiskMeasureTodoVo(
	val id: Long,
	val caseId: Long,
	val caseNo: String,
	val riskCode: String,
	val riskName: String?,
	val content: String,
	val dueDate: String?,
	val wardCode: String?,
	val patientName: String?,
	val bedNo: String?,
	val cureNo: String,
	val ownerEmpNo: String?,
	val ownerName: String?,
	val evidenceForms: List<AdverseEvidenceFormVo> = emptyList(),
)
