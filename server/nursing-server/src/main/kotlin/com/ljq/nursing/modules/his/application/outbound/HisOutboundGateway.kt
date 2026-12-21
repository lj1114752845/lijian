package com.ljq.nursing.modules.his.application.outbound

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.his.api.Direction
import com.ljq.his.api.HisIntegrationAdapter
import com.ljq.his.api.integration.AdapterContext
import com.ljq.his.api.integration.DeliveryAck
import com.ljq.his.api.integration.DeliveryStatus
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.IntegrationPayload
import com.ljq.his.api.integration.IntegrationReceipt
import com.ljq.his.api.integration.IntegrationRegistry
import com.ljq.nursing.common.errorTip
import com.ljq.nursing.modules.care.application.CareRuleEngine
import com.ljq.nursing.modules.care.application.trigger.OutboundResponse
import com.ljq.nursing.modules.his.domain.HisOutboundPushResult
import com.ljq.nursing.modules.his.domain.HisOutboundStatus
import com.ljq.nursing.modules.his.infra.HisOutboundLogJdbcRepository
import com.ljq.nursing.modules.integration.infra.IntegrationMessageCodec
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Instant

/** 护理 → adapter → HIS。只投递标准消息；失败不调度重试，也不放行护理业务。 */
@Service
class HisOutboundGateway(
	private val adapter: HisIntegrationAdapter,
	private val logs: HisOutboundLogJdbcRepository,
	private val integrationCodec: IntegrationMessageCodec,
	private val objectMapper: ObjectMapper,
	private val careRules: CareRuleEngine,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	fun push(message: IntegrationMessage<IntegrationPayload>): HisOutboundPushResult {
		require(message.direction == Direction.OUT) { "HisOutboundGateway 只接受出站消息" }
		IntegrationRegistry.validate(message)
		val category = message.category.trim().uppercase()
		val action = message.action.trim().uppercase()
		val requestId = message.messageId.trim()
		val requestJson = try {
			integrationCodec.encode(message)
		} catch (ex: Exception) {
			return HisOutboundPushResult.invalid("标准消息序列化失败：${ex.errorTip()}")
		}

		val existing = try {
			logs.findByRequest(requestId, category, action)
		} catch (ex: Exception) {
			return failure(message, category, action, "读出站流水失败：${ex.errorTip()}")
		}
		if (existing != null && existing.status in TERMINAL_OK) {
			return success(
				message,
				category,
				action,
				existing.status,
				DeliveryAck(
					messageId = requestId,
					status = if (existing.status == HisOutboundStatus.DUPLICATE) DeliveryStatus.DUPLICATE else DeliveryStatus.ACCEPTED,
					rawResponse = existing.responseJson,
					vendorPath = existing.path,
				),
			)
		}

		val at = Instant.now()
		if (existing == null) {
			val inserted = try {
				logs.insertPending(requestId, category, action, requestJson, at)
			} catch (ex: Exception) {
				return failure(message, category, action, "写出站流水失败：${ex.errorTip()}")
			}
			if (!inserted) {
				val raced = logs.findByRequest(requestId, category, action)
				if (raced != null && raced.status in TERMINAL_OK) {
					return success(
						message,
						category,
						action,
						raced.status,
						DeliveryAck(
							messageId = requestId,
							status = if (raced.status == HisOutboundStatus.DUPLICATE) DeliveryStatus.DUPLICATE else DeliveryStatus.ACCEPTED,
							rawResponse = raced.responseJson,
							vendorPath = raced.path,
						),
					)
				}
				return failure(message, category, action, "同一出站消息正在处理，请重新提交原动作")
			}
		}

		val ack = try {
			adapter.deliver(
				message,
				AdapterContext(
					adapterId = "default",
					hospitalCode = message.hospitalCode,
				),
			)
		} catch (ex: Exception) {
			val failed = failure(message, category, action, ex.errorTip())
			updateLog(requestId, category, action, failed.status, null, failed.errorMsg, at, null)
			return failed
		}

		if (ack.messageId != requestId) {
			val failed = failure(message, category, action, "HIS 应答 messageId 与请求不一致")
			updateLog(requestId, category, action, failed.status, ack.rawResponse, failed.errorMsg, at, ack.vendorPath)
			return failed
		}

		val status = when {
			ack.status == DeliveryStatus.ACCEPTED -> HisOutboundStatus.SUCCESS
			ack.status == DeliveryStatus.DUPLICATE -> HisOutboundStatus.DUPLICATE
			ack.status == DeliveryStatus.UNSUPPORTED -> HisOutboundStatus.UNSUPPORTED
			else -> HisOutboundStatus.FAILED
		}
		val errorMsg = if (ack.accepted) null else ack.error?.message?.ifBlank { "HIS 未确认" }
		updateLog(requestId, category, action, status, ack.rawResponse, errorMsg, at, ack.vendorPath)
		if (!ack.accepted) {
			log.warn("出站失败 category={} action={} requestId={} err={}", category, action, requestId, errorMsg)
		}
		return if (ack.accepted) {
			success(message, category, action, status, ack)
		} else {
			HisOutboundPushResult(
				status = status,
				category = category,
				action = action,
				requestId = requestId,
				errorMsg = errorMsg,
			)
		}
	}

	private fun success(
		message: IntegrationMessage<IntegrationPayload>,
		category: String,
		action: String,
		status: String,
		ack: DeliveryAck<IntegrationReceipt>,
	): HisOutboundPushResult = HisOutboundPushResult(
		status = status,
		category = category,
		action = action,
		requestId = message.messageId,
		onCommitted = { publishOutboundRules(message, ack) },
	)

	private fun failure(
		message: IntegrationMessage<IntegrationPayload>,
		category: String,
		action: String,
		errorMsg: String,
	): HisOutboundPushResult = HisOutboundPushResult(
		status = HisOutboundStatus.FAILED,
		category = category,
		action = action,
		requestId = message.messageId,
		errorMsg = errorMsg,
	)

	private fun updateLog(
		requestId: String,
		category: String,
		action: String,
		status: String,
		responseJson: String?,
		errorMsg: String?,
		at: Instant,
		path: String?,
	) {
		try {
			logs.updateResult(requestId, category, action, status, responseJson, errorMsg, at, path)
		} catch (ex: Exception) {
			log.warn("更新出站流水失败 category={} action={} requestId={}: {}", category, action, requestId, ex.errorTip())
		}
	}

	private fun publishOutboundRules(
		message: IntegrationMessage<IntegrationPayload>,
		ack: DeliveryAck<IntegrationReceipt>,
	) {
		val subject = message.subject ?: return
		val cureNo = subject.visitNo?.trim()?.ifBlank { null } ?: return
		val patientId = subject.patientId?.trim()?.ifBlank { null } ?: return
		val body = mapOf(
			"messageId" to message.messageId,
			"category" to message.category,
			"action" to message.action,
			"subject" to objectMapper.convertValue(subject, Map::class.java),
			"data" to objectMapper.convertValue(message.data, Map::class.java),
		)
		try {
			careRules.publishHisOutbound(
				action = message.action,
				requestId = message.messageId,
				patientId = patientId,
				visitId = subject.visitId,
				cureNo = cureNo,
				body = body,
				category = message.category,
				response = OutboundResponse(
					status = if (ack.status == DeliveryStatus.DUPLICATE) HisOutboundStatus.DUPLICATE else HisOutboundStatus.SUCCESS,
					httpStatus = ack.httpStatus,
					body = parseResponseBody(ack.rawResponse),
					raw = ack.rawResponse,
					vendorPath = ack.vendorPath,
					errorMsg = ack.error?.message,
				),
				at = message.occurredAt,
			)
		} catch (ex: Exception) {
			log.warn("HIS 出站规则触发失败 requestId={}: {}", message.messageId, ex.errorTip())
		}
	}

	private fun parseResponseBody(raw: String?): Any? {
		val text = raw?.trim().orEmpty()
		if (text.isEmpty()) return null
		if (!text.startsWith("{") && !text.startsWith("[")) return text
		return try {
			objectMapper.readTree(text)
		} catch (_: Exception) {
			text
		}
	}

	companion object {
		private val TERMINAL_OK = setOf(HisOutboundStatus.SUCCESS, HisOutboundStatus.DUPLICATE)
	}
}
