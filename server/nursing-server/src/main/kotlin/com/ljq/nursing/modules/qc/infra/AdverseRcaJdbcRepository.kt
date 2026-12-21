package com.ljq.nursing.modules.qc.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

@Repository
class AdverseRcaJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class Row(
		val id: Long,
		val eventId: Long,
		val reviewSummary: String?,
		val directCause: String?,
		val rootCause: String?,
		val fishboneJson: String?,
		val responsibility: String?,
		val finalized: Boolean,
		val analystEmpNo: String?,
		val analystName: String?,
		val analyzedAt: Instant?,
		val createTime: Instant?,
		val updateTime: Instant?,
	)

	fun findByEventId(eventId: Long): Row? {
		val sql = """
			SELECT id, event_id, review_summary, direct_cause, root_cause, fishbone_json, responsibility,
				finalized, analyst_emp_no, analyst_name, analyzed_at, create_time, update_time
			FROM lmn_qc_adverse_rca
			WHERE event_id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRow(rs) }, eventId).firstOrNull()
	}

	fun upsertDraft(
		eventId: Long,
		reviewSummary: String?,
		directCause: String?,
		rootCause: String?,
		fishboneJson: String?,
		responsibility: String?,
		actor: AuditActor,
	): Long {
		val existing = findByEventId(eventId)
		if (existing != null) {
			jdbc.update(
				"""
				UPDATE lmn_qc_adverse_rca
				SET review_summary = ?, direct_cause = ?, root_cause = ?, fishbone_json = ?, responsibility = ?,
					update_time = ?, update_by = ?, update_name = ?
				WHERE event_id = ? AND finalized = 0
				""".trimIndent(),
				reviewSummary,
				directCause,
				rootCause,
				fishboneJson,
				responsibility,
				Timestamp.from(actor.at),
				actor.empNo,
				actor.name,
				eventId,
			)
			return existing.id
		}
		return try {
			jdbc.insertWithIdentity(
				"""
				INSERT INTO lmn_qc_adverse_rca (
					event_id, review_summary, direct_cause, root_cause, fishbone_json, responsibility, finalized,
					create_time, create_by, create_name
				) VALUES (?, ?, ?, ?, ?, ?, 0, ?, ?, ?)
				""".trimIndent(),
			) { ps ->
				ps.setLong(1, eventId)
				ps.setString(2, reviewSummary)
				ps.setString(3, directCause)
				ps.setString(4, rootCause)
				ps.setString(5, fishboneJson)
				ps.setString(6, responsibility)
				ps.setTimestamp(7, Timestamp.from(actor.at))
				ps.setString(8, actor.empNo)
				ps.setString(9, actor.name)
			}
		} catch (ex: DuplicateKeyException) {
			// 并发双开撞 uk_lmn_qc_adverse_rca_event：转更新并取回 id
			jdbc.update(
				"""
				UPDATE lmn_qc_adverse_rca
				SET review_summary = ?, direct_cause = ?, root_cause = ?, fishbone_json = ?, responsibility = ?,
					update_time = ?, update_by = ?, update_name = ?
				WHERE event_id = ? AND finalized = 0
				""".trimIndent(),
				reviewSummary,
				directCause,
				rootCause,
				fishboneJson,
				responsibility,
				Timestamp.from(actor.at),
				actor.empNo,
				actor.name,
				eventId,
			)
			findByEventId(eventId)?.id ?: throw BizException.conflict("RCA 并发冲突，请刷新后重试")
		}
	}

	fun finalize(
		eventId: Long,
		reviewSummary: String?,
		directCause: String?,
		rootCause: String?,
		fishboneJson: String?,
		responsibility: String?,
		actor: AuditActor,
	): Long {
		val existing = findByEventId(eventId)
		if (existing != null) {
			jdbc.update(
				"""
				UPDATE lmn_qc_adverse_rca
				SET review_summary = ?, direct_cause = ?, root_cause = ?, fishbone_json = ?, responsibility = ?,
					finalized = 1, analyst_emp_no = ?, analyst_name = ?, analyzed_at = ?,
					update_time = ?, update_by = ?, update_name = ?
				WHERE event_id = ?
				""".trimIndent(),
				reviewSummary,
				directCause,
				rootCause,
				fishboneJson,
				responsibility,
				actor.empNo,
				actor.name,
				Timestamp.from(actor.at),
				Timestamp.from(actor.at),
				actor.empNo,
				actor.name,
				eventId,
			)
			return existing.id
		}
		return try {
			jdbc.insertWithIdentity(
				"""
				INSERT INTO lmn_qc_adverse_rca (
					event_id, review_summary, direct_cause, root_cause, fishbone_json, responsibility, finalized,
					analyst_emp_no, analyst_name, analyzed_at,
					create_time, create_by, create_name
				) VALUES (?, ?, ?, ?, ?, ?, 1, ?, ?, ?, ?, ?, ?)
				""".trimIndent(),
			) { ps ->
				ps.setLong(1, eventId)
				ps.setString(2, reviewSummary)
				ps.setString(3, directCause)
				ps.setString(4, rootCause)
				ps.setString(5, fishboneJson)
				ps.setString(6, responsibility)
				ps.setString(7, actor.empNo)
				ps.setString(8, actor.name)
				ps.setTimestamp(9, Timestamp.from(actor.at))
				ps.setTimestamp(10, Timestamp.from(actor.at))
				ps.setString(11, actor.empNo)
				ps.setString(12, actor.name)
			}
		} catch (ex: DuplicateKeyException) {
			// 并发双开撞 uk_lmn_qc_adverse_rca_event：转定稿更新并取回 id
			jdbc.update(
				"""
				UPDATE lmn_qc_adverse_rca
				SET review_summary = ?, direct_cause = ?, root_cause = ?, fishbone_json = ?, responsibility = ?,
					finalized = 1, analyst_emp_no = ?, analyst_name = ?, analyzed_at = ?,
					update_time = ?, update_by = ?, update_name = ?
				WHERE event_id = ?
				""".trimIndent(),
				reviewSummary,
				directCause,
				rootCause,
				fishboneJson,
				responsibility,
				actor.empNo,
				actor.name,
				Timestamp.from(actor.at),
				Timestamp.from(actor.at),
				actor.empNo,
				actor.name,
				eventId,
			)
			findByEventId(eventId)?.id ?: throw BizException.conflict("RCA 并发冲突，请刷新后重试")
		}
	}

	private fun mapRow(rs: ResultSet): Row {
		return Row(
			id = rs.getLong("id"),
			eventId = rs.getLong("event_id"),
			reviewSummary = rs.getString("review_summary"),
			directCause = rs.getString("direct_cause"),
			rootCause = rs.getString("root_cause"),
			fishboneJson = rs.getString("fishbone_json"),
			responsibility = rs.getString("responsibility"),
			finalized = rs.getInt("finalized") == 1,
			analystEmpNo = rs.getString("analyst_emp_no"),
			analystName = rs.getString("analyst_name"),
			analyzedAt = rs.getTimestamp("analyzed_at")?.toInstant()?.takeIf { it.epochSecond > 0 },
			createTime = rs.getTimestamp("create_time")?.toInstant()?.takeIf { it.epochSecond > 0 },
			updateTime = rs.getTimestamp("update_time")?.toInstant()?.takeIf { it.epochSecond > 0 },
		)
	}
}
