package com.ljq.nursing.modules.bedside.application

/** 床旁事件出站状态：HIS 未明确 ACK 时不落事件。 */
object BedsideEventStatuses {
	const val SUCCESS = "SUCCESS"
	const val LOCAL = "LOCAL"

	val ALL = setOf(SUCCESS, LOCAL)
}
