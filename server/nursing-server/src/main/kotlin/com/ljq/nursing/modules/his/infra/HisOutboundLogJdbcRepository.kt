package com.ljq.nursing.modules.his.infra

import com.ljq.nursing.modules.his.domain.HisOutboundStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Instant

@Repository
class HisOutboundLogJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class LogRow(
		val id: Long,
		val requestId: String,
		val category: String,
		val action: String,
		val status: String,
		val path: String? = null,
		val requestJson: String? = null,
		val responseJson: String? = null,
		val errorMsg: String? = null,
		val createTime: Instant? = null,
		val updateTime: Instant? = null,
	)

	fun findByRequest(requestId: String, category: String, action: String): LogRow? =
		jdbc.query(
			"""
			SELECT id, request_id, category, action, status, path, request_json, response_json, error_msg,
				create_time, update_time
			FROM lmn_his_outbound_log
			WHERE request_id = ? AND category = ? AND action = ?
			LIMIT 1
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			requestId,
			category,
			action,
		).firstOrNull()

	fun insertPending(
		requestId: String,
		category: String,
		action: String,
		requestJson: String,
		at: Instant,
	): Boolean {
		return try {
			jdbc.update(
				"""
				INSERT INTO lmn_his_outbound_log (
					request_id, category, action, status, request_json, create_time
				) VALUES (?, ?, ?, ?, ?, ?)
				""".trimIndent(),
				requestId,
				category,
				action,
				HisOutboundStatus.PENDING,
				requestJson,
				Timestamp.from(at),
			) > 0
		} catch (_: Exception) {
			false
		}
	}

	fun updateResult(
		requestId: String,
		category: String,
		action: String,
		status: String,
		responseJson: String?,
		errorMsg: String?,
		at: Instant,
		path: String? = null,
	) {
		jdbc.update(
			"""
			UPDATE lmn_his_outbound_log SET
				status = ?,
				path = COALESCE(?, path),
				response_json = ?,
				error_msg = ?,
				update_time = ?
			WHERE request_id = ? AND category = ? AND action = ?
			""".trimIndent(),
			status,
			path,
			responseJson,
			errorMsg?.take(500),
			Timestamp.from(at),
			requestId,
			category,
			action,
		)
	}

	private fun mapRow(rs: java.sql.ResultSet): LogRow =
		LogRow(
			id = rs.getLong("id"),
			requestId = rs.getString("request_id"),
			category = rs.getString("category"),
			action = rs.getString("action"),
			status = rs.getString("status"),
			path = rs.getString("path"),
			requestJson = rs.getString("request_json"),
			responseJson = rs.getString("response_json"),
			errorMsg = rs.getString("error_msg"),
			createTime = rs.getTimestamp("create_time")?.toInstant(),
			updateTime = rs.getTimestamp("update_time")?.toInstant(),
		)
}
