package com.ljq.nursing.modules.nursetask.application

import com.ljq.nursing.common.exception.BizException

/**
 * 护理任务业务类型（写入 `lmn_nurse_task.task_type`）。
 * 床旁 HIS 分类别名见 [com.ljq.nursing.modules.bedside.application.BedsideOrderKinds]。
 */
object NurseTaskTypes {
	/** 扫码配置键：皮试结果文书 sheetCode（床旁 SKIN；非护理任务投影） */
	const val HIS_SKIN_RESULT = "his_skin_result"
	/** HIS 下发任务/通知（HIS_TASK 事件）：通知型，无出站回写 */
	const val HIS_TASK = "his_task"
	/** HIS 手术通知：纯告知任务，落「无需执行」状态，只展示 */
	const val HIS_SURGERY_NOTICE = "his_surgery_notice"
	const val PATROL = "patrol"
	const val SHEET = "sheet"

	// his_care 迁床旁两类；his_surgery 由规则护理包派生，手术本身以 HIS_SURGERY_NOTICE 告知
	val ALL = setOf(
		HIS_TASK, HIS_SURGERY_NOTICE, PATROL, SHEET,
	)

	fun isSheet(taskType: String?): Boolean =
		taskType?.trim()?.equals(SHEET, ignoreCase = true) == true

	fun isSkinResult(taskType: String?): Boolean =
		taskType?.trim()?.equals(HIS_SKIN_RESULT, ignoreCase = true) == true

	/** 打开文书完成：普通 sheet。 */
	fun opensSheet(taskType: String?): Boolean = isSheet(taskType)

	/**
	 * 完成前必须有扫码步骤的任务类型：现行为空（手术准备已退役）。
	 * 床旁扫码在 `lmn_bedside_flow_step`；巡视/文书/术前措施扫码走措施 beforeComplete 快照。
	 * 保留函数作扩展点：将来新增须扫码类型在此登记。
	 */
	fun requiresScanBeforeComplete(taskType: String?): Boolean {
		normalize(taskType) ?: return false
		return false
	}

	fun normalize(raw: String?): String? {
		val v = raw?.trim().orEmpty()
		if (v.isEmpty()) return null
		return ALL.find { it.equals(v, ignoreCase = true) }
	}

	/**
	 * 仅现行护理任务类型可走通用完成。
	 * 已迁床旁/质控的旧 task_type（见 [TaskScanDefaults.obsoleteKeys]）一律拒绝，避免无扫码旁路结案。
	 */
	fun assertCompletable(taskType: String?) {
		if (normalize(taskType) != null) return
		val raw = taskType?.trim().orEmpty()
		if (raw.isNotEmpty() && TaskScanDefaults.obsoleteKeys.any { it.equals(raw, ignoreCase = true) }) {
			throw BizException.badRequest("该任务已迁出护理任务模块，请在床旁/质控对应入口执行")
		}
		throw BizException.badRequest("不支持的任务类型")
	}
}
