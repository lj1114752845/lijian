package com.ljq.nursing.modules.his.application

import com.ljq.his.api.Direction
import com.ljq.his.api.integration.MessageKind
import com.ljq.nursing.modules.his.infra.HisInboundJdbcRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

/**
 * 入站审计事务边界：RECEIVED/FAILED/REJECTED 独立提交，成功标记与业务主事务同提交。
 * message_id 是消息幂等键；request_id 仅用于追踪同一批 HTTP 请求。
 */
@Service
class HisInboundAuditWriter(
	private val repo: HisInboundJdbcRepository,
) {
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	fun insertReceived(
		messageId: String,
		direction: Direction,
		messageKind: MessageKind,
		category: String,
		action: String,
		contractVersion: Int,
		aggregateType: String,
		aggregateId: String,
		subjectKey: String?,
		hospitalCode: String?,
		requestId: String?,
		payloadJson: String?,
		receivedAt: Instant,
	): Long = repo.insert(
		messageId = messageId,
		direction = direction,
		messageKind = messageKind,
		category = category,
		action = action,
		contractVersion = contractVersion,
		aggregateType = aggregateType,
		aggregateId = aggregateId,
		subjectKey = subjectKey,
		hospitalCode = hospitalCode,
		requestId = requestId,
		payloadJson = payloadJson,
		processStatus = "RECEIVED",
		errorMessage = null,
		receivedAt = receivedAt,
	)

	/** 成功类标记加入调用方主事务，与业务落库同提交/同回滚。 */
	@Transactional
	fun mark(id: Long, processStatus: String, errorMessage: String?, processedAt: Instant = Instant.now()) {
		repo.updateProcessStatus(id, processStatus, errorMessage, processedAt)
	}

	/** 失败痕迹独立提交，主事务回滚后仍可对账与重放。 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	fun markFailed(id: Long, errorMessage: String?, processedAt: Instant = Instant.now()) {
		repo.updateProcessStatus(id, "FAILED", errorMessage, processedAt)
	}

	/** 参数/契约/身份校验失败独立提交为 REJECTED。 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	fun markRejected(id: Long, errorMessage: String?, processedAt: Instant = Instant.now()) {
		repo.updateProcessStatus(id, "REJECTED", errorMessage, processedAt)
	}

	/** 重放时独立重置 RECEIVED，避免主事务持锁后进入失败标记事务造成自等待。 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	fun markRetryReceived(id: Long, receivedAt: Instant = Instant.now()) {
		repo.updateProcessStatus(id, "RECEIVED", null, receivedAt)
	}
}
