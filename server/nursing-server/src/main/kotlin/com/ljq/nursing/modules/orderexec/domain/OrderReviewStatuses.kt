package com.ljq.nursing.modules.orderexec.domain

/** 护理侧医嘱审核态（`his_order.review_status`，非 HIS verify_*）。 */
object OrderReviewStatuses {
	const val PENDING = "PENDING"
	const val APPROVED = "APPROVED"
	const val REJECTED = "REJECTED"

	fun normalize(raw: String?): String? {
		val s = raw?.trim()?.uppercase().orEmpty()
		return when (s) {
			PENDING, APPROVED, REJECTED -> s
			else -> null
		}
	}

	fun displayName(raw: String?): String = when (normalize(raw) ?: raw?.trim()?.uppercase().orEmpty()) {
		PENDING -> "待审核"
		APPROVED -> "已通过"
		REJECTED -> "已退回"
		else -> raw?.trim()?.ifBlank { null } ?: "未知"
	}
}
