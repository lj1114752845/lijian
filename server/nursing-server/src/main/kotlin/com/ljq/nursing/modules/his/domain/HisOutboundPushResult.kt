package com.ljq.nursing.modules.his.domain

interface HisOutboundResultCarrier {
	val outboundResult: HisOutboundPushResult
}

fun Any?.outboundPushResultOrNull(): HisOutboundPushResult? = when (this) {
	is HisOutboundPushResult -> this
	is HisOutboundResultCarrier -> outboundResult
	else -> null
}

/** 一次标准消息投递结果；只有 ACCEPTED 或 DUPLICATE 能放行护理业务。 */
data class HisOutboundPushResult(
	val status: String,
	val category: String? = null,
	val action: String? = null,
	val requestId: String? = null,
	val errorMsg: String? = null,
	private val onCommitted: (() -> Unit)? = null,
) {
	val ok: Boolean get() = status == HisOutboundStatus.SUCCESS || status == HisOutboundStatus.DUPLICATE

	/** 规则只能在护理业务事务提交后触发。 */
	fun publishAfterCommit() {
		if (ok) onCommitted?.invoke()
	}

	companion object {
		fun invalid(msg: String) = HisOutboundPushResult(status = "INVALID", errorMsg = msg)
	}
}
