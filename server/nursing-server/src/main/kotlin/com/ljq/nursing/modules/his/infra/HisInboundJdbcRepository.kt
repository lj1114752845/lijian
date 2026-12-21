package com.ljq.nursing.modules.his.infra

import com.ljq.his.api.Direction
import com.ljq.his.api.integration.MessageKind
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.support.GeneratedKeyHolder
import org.springframework.stereotype.Repository
import java.sql.Statement
import java.sql.Timestamp
import java.time.Instant

@Repository
class HisInboundJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class InboundLogRow(
		val id: Long,
		val messageId: String,
		val processStatus: String,
	)

	fun findByMessageId(messageId: String): InboundLogRow? =
		jdbc.query(
			"""
			SELECT id, message_id, process_status
			FROM lmn_his_inbound_log
			WHERE message_id = ?
			LIMIT 1
			""".trimIndent(),
			{ rs, _ ->
				InboundLogRow(
					id = rs.getLong("id"),
					messageId = rs.getString("message_id"),
					processStatus = rs.getString("process_status"),
				)
			},
			messageId,
		).firstOrNull()

	fun existsByMessageId(messageId: String): Boolean = findByMessageId(messageId) != null

	fun insert(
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
		processStatus: String,
		errorMessage: String?,
		receivedAt: Instant,
	): Long {
		val key = GeneratedKeyHolder()
		jdbc.update({ con ->
			val ps = con.prepareStatement(
				"""
				INSERT INTO lmn_his_inbound_log (
					message_id, direction, message_kind, category, action, contract_version,
					aggregate_type, aggregate_id, subject_key, hospital_code, request_id,
					payload_json, process_status, error_message, received_at, processed_at
				) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
				""".trimIndent(),
				Statement.RETURN_GENERATED_KEYS,
			)
			ps.setString(1, messageId)
			ps.setString(2, direction.name)
			ps.setString(3, messageKind.name)
			ps.setString(4, category)
			ps.setString(5, action)
			ps.setInt(6, contractVersion)
			ps.setString(7, aggregateType)
			ps.setString(8, aggregateId)
			ps.setString(9, subjectKey)
			ps.setString(10, hospitalCode)
			ps.setString(11, requestId)
			ps.setString(12, payloadJson)
			ps.setString(13, processStatus)
			ps.setString(14, errorMessage)
			ps.setTimestamp(15, Timestamp.from(receivedAt))
			ps.setTimestamp(16, null)
			ps
		}, key)
		return key.key?.toLong() ?: error("insert his inbound log failed")
	}

	fun updateProcessStatus(id: Long, processStatus: String, errorMessage: String?, processedAt: Instant) {
		jdbc.update(
			"""
			UPDATE lmn_his_inbound_log
			SET process_status = ?, error_message = ?, processed_at = ?
			WHERE id = ?
			""".trimIndent(),
			processStatus,
			errorMessage,
			Timestamp.from(processedAt),
			id,
		)
	}
}
