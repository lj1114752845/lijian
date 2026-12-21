package com.ljq.nursing.modules.qc.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Date
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant
import java.time.LocalDate

@Repository
class AdverseActionJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class Row(
		val id: Long,
		val eventId: Long,
		val content: String,
		val ownerEmpNo: String?,
		val ownerName: String?,
		val dueDate: LocalDate?,
		val evidenceForms: String? = null,
		/** 结论码（[com.ljq.nursing.modules.qc.domain.QcWorkStatuses]）：-1 未完成 / 1 已完成 / 2 已取消。 */
		val status: Int,
		val doneAt: Instant?,
		val followupResult: String?,
		val followupNote: String?,
		val followupEmpNo: String?,
		val followupName: String?,
		val followupAt: Instant?,
		val sortOrder: Int,
		val createTime: Instant?,
		val updateTime: Instant?,
	)

	fun listByEventId(eventId: Long): List<Row> {
		val sql = """
			SELECT id, event_id, content, owner_emp_no, owner_name, due_date,
				evidence_forms, status, done_at,
				followup_result, followup_note,
				followup_emp_no, followup_name, followup_at, sort_order,
				create_time, update_time
			FROM lmn_qc_adverse_action
			WHERE event_id = ?
			ORDER BY sort_order ASC, id ASC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRow(rs) }, eventId)
	}

	fun findById(id: Long): Row? {
		val sql = """
			SELECT id, event_id, content, owner_emp_no, owner_name, due_date,
				evidence_forms, status, done_at,
				followup_result, followup_note,
				followup_emp_no, followup_name, followup_at, sort_order,
				create_time, update_time
			FROM lmn_qc_adverse_action
			WHERE id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRow(rs) }, id).firstOrNull()
	}

	fun insert(
		eventId: Long,
		content: String,
		ownerEmpNo: String?,
		ownerName: String?,
		dueDate: LocalDate?,
		sortOrder: Int,
		evidenceForms: String?,
		actor: AuditActor,
	): Long {
		return jdbc.insertWithIdentity(
			"""
			INSERT INTO lmn_qc_adverse_action (
				event_id, content, owner_emp_no, owner_name, due_date,
				evidence_forms, status, sort_order,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ${WorkStatus.PENDING}, ?, ?, ?, ?)
			""".trimIndent(),
		) { ps ->
			ps.setLong(1, eventId)
			ps.setString(2, content)
			ps.setString(3, ownerEmpNo)
			ps.setString(4, ownerName)
			ps.setDate(5, dueDate?.let { Date.valueOf(it) })
			ps.setString(6, evidenceForms)
			ps.setInt(7, sortOrder)
			ps.setTimestamp(8, Timestamp.from(actor.at))
			ps.setString(9, actor.empNo)
			ps.setString(10, actor.name)
		}
	}

	fun updateMeta(
		id: Long,
		content: String,
		ownerEmpNo: String?,
		ownerName: String?,
		dueDate: LocalDate?,
		sortOrder: Int,
		evidenceForms: String?,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_qc_adverse_action
			SET content = ?, owner_emp_no = ?, owner_name = ?, due_date = ?, sort_order = ?,
				evidence_forms = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			content,
			ownerEmpNo,
			ownerName,
			dueDate?.let { Date.valueOf(it) },
			sortOrder,
			evidenceForms,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun saveEvidenceForms(id: Long, evidenceForms: String?, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_qc_adverse_action
			SET evidence_forms = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${WorkStatus.PENDING}
			""".trimIndent(),
			evidenceForms,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun markDone(id: Long, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_qc_adverse_action
			SET status = ${WorkStatus.DONE}, done_at = ?,
				followup_result = NULL, followup_note = NULL,
				followup_emp_no = NULL, followup_name = NULL, followup_at = NULL,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${WorkStatus.PENDING}
			""".trimIndent(),
			Timestamp.from(actor.at),
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	/** 无效/部分有效打回：回到未完成，保留打回结论与原因，完成证据不删。 */
	fun reopen(id: Long, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_qc_adverse_action
			SET status = ${WorkStatus.PENDING}, done_at = NULL,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${WorkStatus.DONE}
			""".trimIndent(),
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun saveFollowup(
		id: Long,
		result: String,
		note: String?,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_qc_adverse_action
			SET followup_result = ?, followup_note = ?,
				followup_emp_no = ?, followup_name = ?, followup_at = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			result,
			note,
			actor.empNo,
			actor.name,
			Timestamp.from(actor.at),
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun delete(id: Long) {
		jdbc.update("DELETE FROM lmn_qc_adverse_action WHERE id = ?", id)
	}

	fun countByEvent(eventId: Long): Int =
		jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_qc_adverse_action WHERE event_id = ?",
			Int::class.java,
			eventId,
		) ?: 0

	fun countOpenByEvent(eventId: Long): Int =
		jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_qc_adverse_action WHERE event_id = ? AND status = ${WorkStatus.PENDING}",
			Int::class.java,
			eventId,
		) ?: 0

	fun countMissingFollowupByEvent(eventId: Long): Int =
		jdbc.queryForObject(
			"""
			SELECT COUNT(1) FROM lmn_qc_adverse_action
			WHERE event_id = ? AND (followup_result IS NULL OR TRIM(followup_result) = '')
			""".trimIndent(),
			Int::class.java,
			eventId,
		) ?: 0

	/** 待办行：措施 + 事件摘要（护理/质控工作台同源）。 */
	data class TodoRow(
		val action: Row,
		val eventNo: String,
		val eventTitle: String,
		val eventStatus: String,
		val eventType: String,
		val wardCode: String?,
		val deptCode: String?,
		val cureNo: String?,
		val patientName: String?,
		val bedNo: String?,
	)

	/**
	 * 责任人「质控任务」：指派给本人的未完成（-1）与已完成（1）。
	 * 事件含整改中与已结案（整件措施做完 / 结案后仍可见）；工作台待办仍走 [listOpenInScope]。
	 */
	fun listMineByOwner(ownerEmpNo: String): List<TodoRow> {
		val emp = ownerEmpNo.trim()
		if (emp.isEmpty()) return emptyList()
		val sql = """
			SELECT a.id, a.event_id, a.content, a.owner_emp_no, a.owner_name, a.due_date,
				a.evidence_forms, a.status, a.done_at,
				a.followup_result, a.followup_note,
				a.followup_emp_no, a.followup_name, a.followup_at, a.sort_order,
				a.create_time, a.update_time,
				e.event_no, e.title AS event_title, e.status AS event_status, e.event_type,
				e.ward_code, e.dept_code, e.cure_no, e.patient_name, e.bed_no
			FROM lmn_qc_adverse_action a
			INNER JOIN lmn_qc_adverse_event e ON e.id = a.event_id
			WHERE a.status IN (${WorkStatus.PENDING}, ${WorkStatus.DONE})
				AND a.owner_emp_no = ?
				AND e.status IN ('IMPROVING', 'CLOSED')
			ORDER BY (e.status = 'CLOSED'), (a.status = ${WorkStatus.DONE}),
				a.update_time DESC, a.id DESC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapTodoRow(rs) }, emp)
	}

	fun listOpenInScope(
		wardCodes: Collection<String>?,
		deptCodes: Collection<String>?,
		scopeAll: Boolean,
	): List<TodoRow> {
		val sql = StringBuilder(
			"""
			SELECT a.id, a.event_id, a.content, a.owner_emp_no, a.owner_name, a.due_date,
				a.evidence_forms, a.status, a.done_at,
				a.followup_result, a.followup_note,
				a.followup_emp_no, a.followup_name, a.followup_at, a.sort_order,
				a.create_time, a.update_time,
				e.event_no, e.title AS event_title, e.status AS event_status, e.event_type,
				e.ward_code, e.dept_code, e.cure_no, e.patient_name, e.bed_no
			FROM lmn_qc_adverse_action a
			INNER JOIN lmn_qc_adverse_event e ON e.id = a.event_id
			WHERE a.status = ${WorkStatus.PENDING}
				AND e.status = 'IMPROVING'
			""".trimIndent(),
		)
		val args = ArrayList<Any?>()
		if (!scopeAll) {
			val wards = wardCodes.orEmpty().filter { it.isNotBlank() }
			val depts = deptCodes.orEmpty().filter { it.isNotBlank() }
			if (wards.isEmpty() && depts.isEmpty()) return emptyList()
			val parts = ArrayList<String>()
			if (wards.isNotEmpty()) {
				parts += "UPPER(e.ward_code) IN (${wards.joinToString(",") { "?" }})"
				args.addAll(wards.map { it.uppercase() })
			}
			if (depts.isNotEmpty()) {
				parts += "UPPER(e.dept_code) IN (${depts.joinToString(",") { "?" }})"
				args.addAll(depts.map { it.uppercase() })
			}
			sql.append(" AND (").append(parts.joinToString(" OR ")).append(")")
		}
		sql.append(" ORDER BY a.update_time DESC, a.id DESC")
		return jdbc.query(sql.toString(), { rs, _ -> mapTodoRow(rs) }, *args.toTypedArray())
	}

	private fun mapTodoRow(rs: ResultSet): TodoRow {
		return TodoRow(
			action = mapRow(rs),
			eventNo = rs.getString("event_no"),
			eventTitle = rs.getString("event_title"),
			eventStatus = rs.getString("event_status"),
			eventType = rs.getString("event_type"),
			wardCode = rs.getString("ward_code"),
			deptCode = rs.getString("dept_code"),
			cureNo = rs.getString("cure_no"),
			patientName = rs.getString("patient_name"),
			bedNo = rs.getString("bed_no"),
		)
	}

	private fun mapRow(rs: ResultSet): Row {
		val due = rs.getDate("due_date")
		return Row(
			id = rs.getLong("id"),
			eventId = rs.getLong("event_id"),
			content = rs.getString("content"),
			ownerEmpNo = rs.getString("owner_emp_no"),
			ownerName = rs.getString("owner_name"),
			dueDate = due?.toLocalDate(),
			evidenceForms = rs.getString("evidence_forms"),
			status = rs.getInt("status"),
			doneAt = rs.getTimestamp("done_at")?.toInstant()?.takeIf { it.epochSecond > 0 },
			followupResult = rs.getString("followup_result"),
			followupNote = rs.getString("followup_note"),
			followupEmpNo = rs.getString("followup_emp_no"),
			followupName = rs.getString("followup_name"),
			followupAt = rs.getTimestamp("followup_at")?.toInstant()?.takeIf { it.epochSecond > 0 },
			sortOrder = rs.getInt("sort_order"),
			createTime = rs.getTimestamp("create_time")?.toInstant()?.takeIf { it.epochSecond > 0 },
			updateTime = rs.getTimestamp("update_time")?.toInstant()?.takeIf { it.epochSecond > 0 },
		)
	}
}
