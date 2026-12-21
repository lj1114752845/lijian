package com.ljq.nursing.modules.transfusion.application

/** 输血病例状态（lmn_blood_transfusion.status）。 */
object TransfusionStatuses {
	const val ISSUED = "ISSUED"
	const val RECEIVED = "RECEIVED"
	const val INFUSING = "INFUSING"
	const val ENDED = "ENDED"
	const val COMPLETED = "COMPLETED"
	const val REACTION = "REACTION"
	const val CANCELLED = "CANCELLED"
	/** 执行中作废：HIS 停/作废医嘱或执行单时，正在输注的病例被终止。 */
	const val VOIDED = "VOIDED"

	val ALL = setOf(ISSUED, RECEIVED, INFUSING, ENDED, COMPLETED, REACTION, CANCELLED, VOIDED)
	val ACTIVE = setOf(ISSUED, RECEIVED, INFUSING)
	val FINISHED = setOf(ENDED, COMPLETED, REACTION, CANCELLED, VOIDED)

	fun normalize(raw: String?): String? {
		val v = raw?.trim()?.uppercase().orEmpty()
		if (v.isEmpty()) return null
		return if (v in ALL) v else null
	}

	fun isActive(status: String?): Boolean = normalize(status) in ACTIVE
}
