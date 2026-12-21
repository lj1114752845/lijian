package com.ljq.nursing.modules.bedside.application

/**
 * HIS 医嘱入站 → 床旁领域分类（字符串别名，不写护理任务 task_type）。
 */
object BedsideOrderKinds {
	const val MED_ADMIN = "his_med_admin"
	const val SPECIMEN = "his_specimen"
	const val SKIN_TEST = "his_skin_test"
	const val CARE_OP = "his_care_op"
	const val CARE_OP_SCAN = "his_care_op_scan"

	/**
	 * @return 床旁领域类型；护理只认 adapter 归一后的标准码（CARE_OP/CARE_OP_SCAN 由 adapter 分类），
	 * 未识别返回 null（调用方跳过不建任务/作业；his_care 兜底已退役，映射责任在 adapter）。
	 */
	fun classify(orderClass: String?, skinTestRequired: Boolean): String? {
		if (skinTestRequired) return SKIN_TEST
		return when (orderClass?.trim()?.uppercase()) {
			"LAB" -> SPECIMEN
			"DRUG" -> MED_ADMIN
			"CARE_OP" -> CARE_OP
			"CARE_OP_SCAN" -> CARE_OP_SCAN
			else -> null
		}
	}
}
