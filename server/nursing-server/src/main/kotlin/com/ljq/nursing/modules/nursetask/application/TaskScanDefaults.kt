package com.ljq.nursing.modules.nursetask.application

/**
 * 仍走 `lmn_nurse_task` + `TASK.{taskType}` 的类型默认配置。
 * 床旁执行（用药/输液/皮试核对/发药/输血/抽血）扫码已迁 `lmn_bedside_flow_step`，此处不再提供 beforeComplete。
 */
object TaskScanDefaults {
	const val PATIENT = """{"beforeComplete":[{"op":"scan","label":"床号","expect":"pat.bedNo","scope":"patient"},{"op":"scan","label":"腕带","expect":"pat.cureNo","scope":"patient"}]}"""
	const val NONE = """{"beforeComplete":[]}"""
	const val SKIN_RESULT = """{"sheetCode":"SKIN_TEST"}"""

	fun jsonFor(taskType: String): String = when (taskType) {
		NurseTaskTypes.HIS_SKIN_RESULT -> SKIN_RESULT
		else -> NONE
	}

	/**
	 * 仅种子仍留在系统配置的 TASK 类型。
	 * 巡视/文书任务扫码已迁措施模板 beforeComplete 快照，不再种 TASK.patrol / TASK.sheet。
	 */
	val seeds: List<Triple<String, String, Int>> = listOf(
		Triple(NurseTaskTypes.HIS_SKIN_RESULT, "皮试结果文书", 45),
		Triple(NurseTaskTypes.HIS_TASK, "HIS 下发", 85),
	)

	/**
	 * 已迁床旁/质控/规则派生的旧 task_type：同步脚本删 TASK.{key} 配置，并取消该类型开放护理任务。
	 * 勿把仍在用的 patrol/sheet 任务类型放进来（配置废弃见 [SysConfigBaselineRows.obsoleteFixed]）。
	 */
	val obsoleteKeys: Set<String> = setOf(
		"his_med_admin",
		"his_care",
		"his_surgery",
		"his_specimen",
		"his_skin_test",
		"his_dispense",
		"his_blood_verify",
		"his_blood_start",
		"his_blood_patrol",
		"his_blood_end",
		"qc_adverse",
		"qc_check",
		"qc_risk",
	)
}
