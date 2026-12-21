package com.ljq.nursing.modules.bedside.application

/** 床旁流程步骤类型；线性主链只推进 EXEC/TOUR/RECORD，独立入口由 is_entry 标记。 */
object BedsideStepTypes {
	const val EXEC = "EXEC"
	const val TOUR = "TOUR"
	const val RECORD = "RECORD"

	val ALL = setOf(EXEC, TOUR, RECORD)

	fun normalize(raw: String?): String? {
		val v = raw?.trim()?.uppercase().orEmpty()
		if (v.isEmpty()) return null
		return if (v in ALL) v else null
	}

	/** 巡视类步骤：按 ui_options.intervalMinutes 卡点。 */
	fun isTour(raw: String?): Boolean = raw?.trim().equals(TOUR, ignoreCase = true)

	/** 文书类步骤：只能随最终文书归档完成。 */
	fun isRecord(raw: String?): Boolean = raw?.trim().equals(RECORD, ignoreCase = true)
}

/** 床旁标准步骤码；配置可新增，任何步骤均可改码、停用或删除。 */
object BedsideStepCodes {
	const val START = "START"
	const val END = "END"
	const val EXEC = "EXEC"
	const val RESULT = "RESULT"
	const val VERIFY = "VERIFY"
	const val TOUR = "TOUR"
	/** 标本送检/交接：采集后的本地交接节点（参照 HIRP011 014，厂方无护理写 API，默认不出站）。 */
	const val SEND = "SEND"
}
