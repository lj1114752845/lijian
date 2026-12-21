package com.ljq.nursing.common.visit

/**
 * 就诊状态 code（对齐 lmn_sys_metadata.VISIT_STATUS）。
 * reserved1=1 表示可上病区床位卡（在床）；业务默认按下表判断，元数据可扩展。
 */
object VisitStatuses {
	const val IN = "IN"
	const val OUT = "OUT"
	const val WARD_IN = "WARD_IN"
	const val WARD_OUT = "WARD_OUT"
	const val CANCEL_WARD_IN = "CANCEL_WARD_IN"
	const val CANCEL_WARD_OUT = "CANCEL_WARD_OUT"
	const val TRANSFER = "TRANSFER"

	/**
	 * 默认在床集合；与元数据 VISIT_STATUS.reserved1=1 约定一致
	 *（含 CANCEL_WARD_OUT：取消出病区后仍在床）。
	 */
	private val defaultOnBed = setOf(IN, WARD_IN, TRANSFER, CANCEL_WARD_OUT, "0")

	/** SQL IN 列表用的在床状态（大写）。 */
	fun onBedStatusCodes(): List<String> = defaultOnBed.toList()

	/** 在床状态 SQL IN 片段，供 EXISTS 过滤在院病人使用；显式排序规则避免与业务表 general_ci 冲突。 */
	val ON_BED_SQL_IN: String =
		defaultOnBed.joinToString(",") { "'$it' COLLATE utf8mb4_unicode_ci" }

	fun isOnBed(status: String?): Boolean {
		val s = status?.trim().orEmpty()
		if (s.isEmpty()) return false
		return s.uppercase() in defaultOnBed || s == "0"
	}

	/** 床位卡 stayStatus：in / out */
	fun stayStatus(status: String?): String = if (isOnBed(status)) "in" else "out"
}
