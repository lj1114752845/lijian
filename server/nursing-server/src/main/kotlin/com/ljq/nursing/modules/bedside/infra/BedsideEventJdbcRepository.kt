package com.ljq.nursing.modules.bedside.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.id.TimeOrderedUuid
import com.ljq.nursing.modules.bedside.application.BedsideEventStatuses
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

@Repository
class BedsideEventJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class Insert(
		val workId: String,
		val category: String,
		val action: String,
		val actionName: String,
		val subjectKey: String,
		val eventAt: Instant,
		val operEmpNo: String?,
		val operName: String?,
		val otherEmpNo: String?,
		val otherName: String?,
		val payloadJson: String?,
		val outboundStatus: String = BedsideEventStatuses.SUCCESS,
		val requestId: String,
		val hisAck: String? = null,
	)

	data class EventRow(
		val id: String,
		val workId: String,
		val category: String,
		val action: String,
		val actionName: String,
		val subjectKey: String,
		val eventAt: Instant,
		val operEmpNo: String?,
		val operName: String?,
		val otherEmpNo: String?,
		val otherName: String?,
		val payloadJson: String?,
		val outboundStatus: String,
		val requestId: String,
		val hisAck: String?,
	)

	private val cols = """
		id, work_id, category, action, action_name, subject_key, event_at,
		oper_emp_no, oper_name, other_emp_no, other_name, payload_json,
		outbound_status, request_id, his_ack
	""".trimIndent()

	fun findById(id: String): EventRow? =
		jdbc.query("SELECT $cols FROM lmn_bedside_event WHERE id = ?", { rs, _ -> map(rs) }, id.trim())
			.firstOrNull()

	fun findBySubjectKey(key: String): EventRow? =
		jdbc.query("SELECT $cols FROM lmn_bedside_event WHERE subject_key = ?", { rs, _ -> map(rs) }, key.trim())
			.firstOrNull()

	fun findByWorkAndAction(workId: String, action: String): EventRow? =
		findBySubjectKey("BE-WORK:${workId.trim()}:${action.trim().uppercase()}")

	fun listByWork(workId: String): List<EventRow> =
		jdbc.query(
			"SELECT $cols FROM lmn_bedside_event WHERE work_id = ? ORDER BY event_at ASC",
			{ rs, _ -> map(rs) },
			workId.trim(),
		)

	fun insert(row: Insert, actor: AuditActor): String {
		val id = TimeOrderedUuid.next()
		val now = Timestamp.from(actor.at)
		jdbc.update(
			"""
			INSERT INTO lmn_bedside_event (
				id, work_id, category, action, action_name, subject_key, event_at,
				oper_emp_no, oper_name, other_emp_no, other_name, payload_json,
				outbound_status, request_id, his_ack,
				create_time, update_by, update_name
			) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
			""".trimIndent(),
			id,
			row.workId,
			row.category.trim().uppercase(),
			row.action.trim().uppercase(),
			row.actionName,
			row.subjectKey,
			Timestamp.from(row.eventAt),
			row.operEmpNo,
			row.operName,
			row.otherEmpNo,
			row.otherName,
			row.payloadJson,
			row.outboundStatus,
			row.requestId,
			row.hisAck,
			now,
			actor.empNo,
			actor.name,
		)
		return id
	}

	private fun map(rs: ResultSet): EventRow = EventRow(
		id = rs.getString("id"),
		workId = rs.getString("work_id"),
		category = rs.getString("category"),
		action = rs.getString("action"),
		actionName = rs.getString("action_name"),
		subjectKey = rs.getString("subject_key"),
		eventAt = rs.getTimestamp("event_at").toInstant(),
		operEmpNo = rs.getString("oper_emp_no"),
		operName = rs.getString("oper_name"),
		otherEmpNo = rs.getString("other_emp_no"),
		otherName = rs.getString("other_name"),
		payloadJson = rs.getString("payload_json"),
		outboundStatus = rs.getString("outbound_status"),
		requestId = rs.getString("request_id"),
		hisAck = rs.getString("his_ack"),
	)
}
