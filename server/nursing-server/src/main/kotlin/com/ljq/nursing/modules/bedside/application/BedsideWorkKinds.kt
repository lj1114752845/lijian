package com.ljq.nursing.modules.bedside.application

/** 床旁标准出站类别（lmn_bedside_work.category）。输血已独立到 lmn_blood_*。 */
object BedsideWorkKinds {
	const val MED_ORAL = "MED_ORAL"
	const val MED_INJECT = "MED_INJECT"
	const val INFUSION = "INFUSION"
	const val SKIN = "SKIN"
	/** 标本采集：血/尿/痰等标本类型为属性而非类别；对齐 HIS 模拟器 HIRP011「013 样本采集」。取代旧 LAB_DRAW。 */
	const val SPECIMEN = "SPECIMEN"
	/** 护理治疗（无器具码配置）：类别由 adapter 入站定；扫码内容完全由流程配置驱动。 */
	const val CARE_OP = "CARE_OP"
	/** 护理治疗·器具（默认配置含器具码）：与 CARE_OP 同处理器，差异仅在流程配置。 */
	const val CARE_OP_SCAN = "CARE_OP_SCAN"

	val ALL = setOf(MED_ORAL, MED_INJECT, INFUSION, SKIN, SPECIMEN, CARE_OP, CARE_OP_SCAN)
	val EXEC_UI = setOf(MED_ORAL, MED_INJECT, INFUSION, SKIN, SPECIMEN, CARE_OP, CARE_OP_SCAN)
	val MED = setOf(MED_ORAL, MED_INJECT)

	fun normalize(raw: String?): String? {
		val v = raw?.trim()?.uppercase().orEmpty()
		if (v.isEmpty()) return null
		return if (v in ALL) v else null
	}

	fun fromMedExecMode(mode: String): String =
		when (mode.trim().uppercase()) {
			"ORAL" -> MED_ORAL
			"INJECT" -> MED_INJECT
			"INFUSION" -> INFUSION
			else -> throw IllegalArgumentException("未知 medExecMode: $mode")
		}
}
