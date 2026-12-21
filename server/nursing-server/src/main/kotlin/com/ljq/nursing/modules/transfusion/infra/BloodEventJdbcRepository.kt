package com.ljq.nursing.modules.transfusion.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.id.TimeOrderedUuid
import com.ljq.nursing.modules.transfusion.application.BloodEventCodes
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

@Repository
class BloodEventJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class EventRow(
		val id: String,
		val transfusionId: String,
		val bagId: String?,
		val subjectKey: String,
		val category: String,
		val action: String,
		val actionName: String,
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

	data class Insert(
		val transfusionId: String,
		val bagId: String?,
		val category: String,
		val action: String,
		val actionName: String,
		val eventAt: Instant,
		val operEmpNo: String?,
		val operName: String?,
		val otherEmpNo: String?,
		val otherName: String?,
		val payloadJson: String?,
		val outboundStatus: String,
		val requestId: String,
		val hisAck: String? = null,
	)

	private val cols = """
		id, transfusion_id, bag_id, subject_key, category, action, action_name, event_at,
		oper_emp_no, oper_name, other_emp_no, other_name, payload_json,
		outbound_status, request_id, his_ack
	""".trimIndent()

	fun findBySubjectKey(key: String): EventRow? =
		jdbc.query("SELECT $cols FROM lmn_blood_event WHERE subject_key = ?", { rs, _ -> map(rs) }, key.trim())
			.firstOrNull()

	fun findById(id: String): EventRow? =
		jdbc.query("SELECT $cols FROM lmn_blood_event WHERE id = ?", { rs, _ -> map(rs) }, id.trim())
			.firstOrNull()

	fun findByBagAndAction(bagId: String, action: String): EventRow? =
		jdbc.query(
			"SELECT $cols FROM lmn_blood_event WHERE bag_id = ? AND action = ? LIMIT 1",
			{ rs, _ -> map(rs) },
			bagId.trim(),
			action.trim().uppercase(),
		).firstOrNull()

	fun listByCase(transfusionId: String): List<EventRow> =
		jdbc.query(
			"SELECT $cols FROM lmn_blood_event WHERE transfusion_id = ? ORDER BY event_at ASC, create_time ASC",
			{ rs, _ -> map(rs) },
			transfusionId.trim(),
		)

	fun listByBag(bagId: String): List<EventRow> =
		jdbc.query(
			"SELECT $cols FROM lmn_blood_event WHERE bag_id = ? ORDER BY event_at ASC, create_time ASC",
			{ rs, _ -> map(rs) },
			bagId.trim(),
		)

	fun insert(row: Insert, actor: AuditActor): String {
		val id = TimeOrderedUuid.next()
		val action = row.action.trim().uppercase()
		val key = if (row.bagId != null) {
			BloodEventCodes.bagSubjectKey(row.bagId, action)
		} else {
			BloodEventCodes.caseSubjectKey(row.transfusionId, action)
		}
		val requestId = row.requestId.trim()
		require(requestId == key) { "输血事件 requestId 必须与 subjectKey 一致" }
		val now = Timestamp.from(actor.at)
		jdbc.update(
			"""
			INSERT INTO lmn_blood_event (
				id, transfusion_id, bag_id, subject_key, category, action, action_name, event_at,
				oper_emp_no, oper_name, other_emp_no, other_name, payload_json,
				outbound_status, request_id, his_ack, create_time
			) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
			""".trimIndent(),
			id,
			row.transfusionId,
			row.bagId,
			key,
			row.category.trim().uppercase(),
			action,
			row.actionName.trim(),
			Timestamp.from(row.eventAt),
			row.operEmpNo?.trim()?.takeIf { it.isNotEmpty() },
			row.operName?.trim()?.takeIf { it.isNotEmpty() },
			row.otherEmpNo?.trim()?.takeIf { it.isNotEmpty() },
			row.otherName?.trim()?.takeIf { it.isNotEmpty() },
			row.payloadJson,
			row.outboundStatus,
			requestId,
			row.hisAck,
			now,
		)
		return id
	}

	private fun map(rs: ResultSet): EventRow =
		EventRow(
			id = rs.getString("id"),
			transfusionId = rs.getString("transfusion_id"),
			bagId = rs.getString("bag_id"),
			subjectKey = rs.getString("subject_key"),
			category = rs.getString("category"),
			action = rs.getString("action"),
			actionName = rs.getString("action_name"),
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
