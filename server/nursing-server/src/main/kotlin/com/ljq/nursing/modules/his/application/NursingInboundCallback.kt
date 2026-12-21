package com.ljq.nursing.modules.his.application

import com.ljq.his.api.HisInboundBatchAck
import com.ljq.his.api.HisInboundCallback
import com.ljq.his.api.integration.IntegrationError
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.IntegrationPayload
import com.ljq.his.api.integration.InboundStatus
import com.ljq.his.api.integration.ProcessingResult
import com.ljq.nursing.common.errorTip
import com.ljq.nursing.common.exception.BizException
import org.springframework.stereotype.Component

/** [HisInboundCallback] 的护理实现：逐条处理标准消息，单条失败不阻断同批其余消息。 */
@Component
class NursingInboundCallback(
	private val inbound: HisInboundService,
) : HisInboundCallback {
	override fun accept(events: List<IntegrationMessage<IntegrationPayload>>, requestId: String?): HisInboundBatchAck =
		HisInboundBatchAck(events.map { ackOne(it, requestId) })

	private fun ackOne(message: IntegrationMessage<IntegrationPayload>, requestId: String?): ProcessingResult =
		try {
			inbound.dispatch(message, requestId)
		} catch (ex: Exception) {
			val rejected = ex is BizException || ex is IllegalArgumentException
			ProcessingResult(
				messageId = message.messageId,
				status = if (rejected) InboundStatus.REJECTED else InboundStatus.FAILED,
				error = IntegrationError(
					code = if (ex is BizException) ex.code.toString() else if (rejected) "INVALID_MESSAGE" else "INTERNAL_ERROR",
					message = ex.errorTip(),
					retryable = !rejected,
				),
			)
		}
}
