package com.ljq.nursing.modules.nursetask.application

/**
 * 护理任务 `lmn_nurse_task.source_type`。
 * 床旁作业来源见 [com.ljq.nursing.modules.bedside.application.BedsideSourceTypes]。
 * 不良/检查待办已抽离质控接口，不再作为护理任务来源。
 */
object NurseTaskSourceTypes {
	const val CARE_RULE = "CARE_RULE"
	const val HIS_EXEC = "HIS_EXEC"
	/** HIS 下发任务/通知（HIS_TASK 事件）；source_ref_id = 厂家任务唯一号 */
	const val HIS_TASK = "HIS_TASK"
	const val MANUAL = "MANUAL"
	/** 流程派生的填文书任务 */
	const val SHEET = "SHEET"
	/** 高危防护一次性措施；source_ref_id = measureId；仍投影为护理任务（patrol） */
	const val RISK_MEASURE = "RISK_MEASURE"
	/** HIS 手术通知；source_ref_id = HIS 手术唯一号 */
	const val SURGERY = "SURGERY"

	val ALL = setOf(
		CARE_RULE, HIS_EXEC, HIS_TASK, MANUAL, SHEET, RISK_MEASURE, SURGERY,
	)

	fun normalize(raw: String?): String? {
		val v = raw?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return null
		return if (v in ALL) v else null
	}
}
