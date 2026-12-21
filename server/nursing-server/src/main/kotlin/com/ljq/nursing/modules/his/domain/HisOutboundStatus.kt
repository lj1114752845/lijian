package com.ljq.nursing.modules.his.domain

import com.ljq.nursing.common.exception.BizException

object HisOutboundStatus {
	const val PENDING = "PENDING"
	const val SUCCESS = "SUCCESS"
	const val DUPLICATE = "DUPLICATE"
	const val FAILED = "FAILED"
	const val UNSUPPORTED = "UNSUPPORTED"

	fun requireAck(push: HisOutboundPushResult, failPrefix: String) {
		if (push.status == SUCCESS || push.status == DUPLICATE) return
		val detail = push.errorMsg?.trim()?.takeIf { it.isNotEmpty() }
		throw BizException.badRequest(if (detail.isNullOrEmpty()) failPrefix else "$failPrefix：$detail")
	}
}
