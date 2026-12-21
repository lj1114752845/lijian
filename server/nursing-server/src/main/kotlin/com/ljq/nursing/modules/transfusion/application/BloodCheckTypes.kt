package com.ljq.nursing.modules.transfusion.application

/** 输血核对类型：核收 / 床旁双人核对。 */
object BloodCheckTypes {
	const val ISSUE = "ISSUE"
	const val BEDSIDE = "BEDSIDE"

	val ALL = setOf(ISSUE, BEDSIDE)

	fun normalize(raw: String?): String? {
		val v = raw?.trim()?.uppercase().orEmpty()
		if (v.isEmpty()) return null
		return if (v in ALL) v else null
	}
}
