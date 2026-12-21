package com.ljq.nursing.modules.orderexec.domain

/**
 * HIS 医嘱业务态（`his_order.order_status`），与护理 `review_status` 分开。
 * 现行：NEW|VERIFIED|STOPPED|CANCELLED。厂家杂码（CANCEL/CA/DC/VOID）须在 his-adapter 转成 CANCELLED。
 */
object HisOrderStatuses {
	const val NEW = "NEW"
	const val VERIFIED = "VERIFIED"
	const val STOPPED = "STOPPED"
	const val CANCELLED = "CANCELLED"

	fun normalize(raw: String?): String = raw?.trim()?.uppercase().orEmpty()

	/**
	 * 停/作废关单码 → 现行 STOPPED|CANCELLED；其它返回 null。
	 * 院端常只推医嘱号+状态，入站走「只改状态、保留开立快照」。
	 */
	fun closeStatusOrNull(raw: String?): String? = when (normalize(raw)) {
		STOPPED, "STOP" -> STOPPED
		CANCELLED, "CANCEL", "CA", "DC", "VOID" -> CANCELLED
		else -> null
	}

	/** 已作废/停止：不能再做开立审核。 */
	fun blocksNurseReview(orderStatus: String?): Boolean {
		val s = normalize(orderStatus)
		return s == STOPPED || s == CANCELLED
	}

	fun displayName(orderStatus: String?): String = when (normalize(orderStatus)) {
		NEW -> "新开"
		VERIFIED -> "已校对"
		STOPPED -> "停止"
		CANCELLED -> "作废"
		else -> orderStatus?.trim()?.ifBlank { null } ?: "未知"
	}
}
