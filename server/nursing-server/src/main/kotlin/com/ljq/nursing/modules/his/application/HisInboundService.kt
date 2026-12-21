package com.ljq.nursing.modules.his.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.his.api.Direction
import com.ljq.his.api.integration.CustomEventData
import com.ljq.his.api.integration.IntegrationError
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.IntegrationPayload
import com.ljq.his.api.integration.IntegrationRegistry
import com.ljq.his.api.integration.InboundStatus
import com.ljq.his.api.integration.ProcessingReceipt
import com.ljq.his.api.integration.ProcessingResult
import com.ljq.nursing.common.errorTip
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.care.application.CareRuleEngine
import com.ljq.nursing.modules.his.infra.HisInboundJdbcRepository
import com.ljq.nursing.modules.integration.application.IntegrationInboundBindingRegistry
import org.slf4j.LoggerFactory
import org.springframework.dao.DuplicateKeyException
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant

/**
 * HIS 标准入站编排：messageId 幂等优先，随后只走标准 category/action Binding。
 * 业务与成功审计同事务提交；规则引擎在提交后执行。失败回滚业务并返回 FAILED/REJECTED。
 * 业务事务使用 RC，确保锁等待后的就诊、护理关闭和高危转归读取最新已提交状态。
 */
@Service
class HisInboundService(
	private val repo: HisInboundJdbcRepository,
	private val audit: HisInboundAuditWriter,
	private val mapper: ObjectMapper,
	private val careRules: CareRuleEngine,
	private val ruleOnlyFallback: HisInboundRuleOnlyFallback,
	private val integrationBindings: IntegrationInboundBindingRegistry,
	transactionManager: PlatformTransactionManager,
) {
	private val log = LoggerFactory.getLogger(javaClass)
	private val tx = TransactionTemplate(transactionManager).apply {
		isolationLevel = TransactionDefinition.ISOLATION_READ_COMMITTED
	}

	fun dispatch(message: IntegrationMessage<IntegrationPayload>, requestId: String? = null): ProcessingResult {
		val messageId = message.messageId.trim()
		require(messageId.isNotEmpty()) { "messageId 不能为空" }
		if (message.direction != Direction.IN) {
			return failure(
				messageId = messageId,
				ex = IllegalArgumentException("HIS 入站只接收 direction=IN 消息"),
				rowId = null,
			)
		}
		val existing = repo.findByMessageId(messageId)
		if (existing != null && existing.processStatus in TERMINAL_OK) {
			return ProcessingResult(messageId = messageId, status = InboundStatus.DUPLICATE, duplicate = true)
		}

		val now = Instant.now()
		val payload = runCatching { mapper.writeValueAsString(message) }.getOrNull()
		val rowId = try {
			if (existing != null) {
				audit.markRetryReceived(existing.id, now)
				existing.id
			} else {
				audit.insertReceived(
					messageId = messageId,
					direction = message.direction,
					messageKind = message.messageKind,
					category = message.category,
					action = message.action,
					contractVersion = message.contractVersion,
					aggregateType = message.aggregate.type,
					aggregateId = message.aggregate.id,
					subjectKey = subjectKey(message),
					hospitalCode = message.hospitalCode?.trim()?.ifBlank { null },
					requestId = requestId?.trim()?.ifBlank { null },
					payloadJson = payload,
					receivedAt = now,
				)
			}
		} catch (_: DuplicateKeyException) {
			return ProcessingResult(messageId = messageId, status = InboundStatus.DUPLICATE, duplicate = true)
		} catch (ex: Exception) {
			log.error("HIS inbound audit insert failed messageId={}", messageId, ex)
			return failure(messageId, ex, rowId = null)
		}

		return try {
			val outcome = tx.execute {
				// 幂等检查之后才验证标准契约；CUSTOM 也由同一 Registry 校验。
				IntegrationRegistry.validate(message)
				val binding = integrationBindings.dispatch(message)
				val summary = binding?.summary
				val status: InboundStatus
				val triggers: List<HisRuleTrigger>
				val receipt: ProcessingReceipt?
				if (summary != null) {
					status = InboundStatus.APPLIED
					triggers = summary.allRuleTriggers()
					receipt = ProcessingReceipt(
						created = summary.created,
						updated = summary.updated,
						skipped = summary.skipped,
						details = mapOf("disabled" to summary.disabled.toString()),
					)
				} else {
					val fallback = ruleOnlyFallback.triggerFor(message)
					if (fallback == null) {
						status = InboundStatus.RECEIVED
						triggers = emptyList()
						receipt = null
					} else {
						status = InboundStatus.RULE_ONLY
						triggers = listOf(fallback)
						receipt = ProcessingReceipt()
					}
				}
				if (status != InboundStatus.RECEIVED) {
					audit.mark(rowId, status.name, null, Instant.now())
				}
				InboundDispatchOutcome(ProcessingResult(messageId = messageId, status = status, receipt = receipt), triggers)
			}

			val adapterFields = adapterFields(message)
			for (trigger in outcome.triggers) {
				try {
					careRules.publishHisInbound(
						trigger,
						eventId = messageId,
						category = message.category,
						adapterFields = adapterFields,
						at = message.occurredAt,
					)
				} catch (ex: Exception) {
					// 规则引擎自行记录失败；业务已落库，不能因规则发布失败回滚或改标 FAILED。
					log.error(
						"HIS inbound rule publish failed messageId={} category={} action={} trigger={}",
						messageId, message.category, message.action, trigger.eventCode, ex,
					)
				}
			}
			outcome.result
		} catch (ex: Exception) {
			failure(messageId, ex, rowId)
		}
	}

	private fun failure(
		messageId: String,
		ex: Exception,
		rowId: Long?,
	): ProcessingResult {
		val rejected = ex is BizException || ex is IllegalArgumentException
		val status = if (rejected) InboundStatus.REJECTED else InboundStatus.FAILED
		val tip = ex.errorTip()
		if (rowId != null) {
			runCatching {
				if (rejected) audit.markRejected(rowId, tip, Instant.now())
				else audit.markFailed(rowId, tip, Instant.now())
			}.onFailure { log.error("HIS inbound audit mark failed messageId={} status={}", messageId, status, it) }
		}
		log.error("HIS inbound failed messageId={} status={}: {}", messageId, status, tip)
		return ProcessingResult(
			messageId = messageId,
			status = status,
			error = IntegrationError(
				code = if (ex is BizException) ex.code.toString() else if (rejected) "INVALID_MESSAGE" else "INTERNAL_ERROR",
				message = tip,
				retryable = !rejected,
			),
		)
	}

	private fun subjectKey(message: IntegrationMessage<IntegrationPayload>): String? =
		message.subject?.visitNo?.trim()?.takeIf { it.isNotEmpty() }
			?: message.subject?.patientId?.trim()?.takeIf { it.isNotEmpty() }
			?: message.aggregate.id.trim().takeIf { it.isNotEmpty() }

	@Suppress("UNCHECKED_CAST")
	private fun adapterFields(message: IntegrationMessage<IntegrationPayload>): Map<String, Any?> {
		val fields = runCatching {
			mapper.convertValue(message.data, Map::class.java) as Map<String, Any?>
		}.getOrDefault(emptyMap()).toMutableMap()
		if (message.data is CustomEventData) {
			fields.putAll((message.data as CustomEventData).facts)
		}
		return fields
	}

	private data class InboundDispatchOutcome(
		val result: ProcessingResult,
		val triggers: List<HisRuleTrigger>,
	)

	private companion object {
		val TERMINAL_OK = setOf("APPLIED", "RULE_ONLY", "DUPLICATE")
	}
}
