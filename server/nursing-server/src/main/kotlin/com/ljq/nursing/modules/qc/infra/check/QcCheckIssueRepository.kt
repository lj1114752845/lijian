package com.ljq.nursing.modules.qc.infra.check

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.qc.infra.QcCheckPlanJdbcRepository
import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.LocalDate

/** 检查整改问题读写（行契约仍在 [QcCheckPlanJdbcRepository]）。 */
@Repository
class QcCheckIssueRepository(
	private val jdbc: JdbcTemplate,
	private val scores: QcCheckScoreRepository,
) {
	private val issueSelectCols = """
		id, record_id, item_id, item_content, description, severity,
		owner_emp_no, owner_name, due_date, cure_no,
		evidence_forms, status,
		done_note, done_at,
		followup_result, followup_note, followup_emp_no, followup_name, followup_at
	""".trimIndent()

	fun listIssues(recordId: Long): List<QcCheckPlanJdbcRepository.IssueRow> {
		val sql = """
			SELECT $issueSelectCols
			FROM lmn_qc_check_issue WHERE record_id = ?
			ORDER BY id ASC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapIssue(rs) }, recordId)
	}

	fun listIssuesByRecordIds(recordIds: Collection<Long>): List<QcCheckPlanJdbcRepository.IssueRow> {
		val keys = recordIds.distinct()
		if (keys.isEmpty()) return emptyList()
		val placeholders = keys.joinToString(",") { "?" }
		val sql = """
			SELECT $issueSelectCols
			FROM lmn_qc_check_issue
			WHERE record_id IN ($placeholders)
			ORDER BY record_id ASC, id ASC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapIssue(rs) }, *keys.toTypedArray())
	}

	fun findIssueById(id: Long): QcCheckPlanJdbcRepository.IssueRow? {
		val sql = """
			SELECT $issueSelectCols
			FROM lmn_qc_check_issue WHERE id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapIssue(rs) }, id).firstOrNull()
	}

	fun countOpenByRecord(recordId: Long): Int {
		return jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_qc_check_issue WHERE record_id = ? AND status = ${WorkStatus.PENDING}",
			Int::class.javaObjectType,
			recordId,
		) ?: 0
	}

	fun countMissingFollowupByRecord(recordId: Long): Int {
		return jdbc.queryForObject(
			"""
			SELECT COUNT(1) FROM lmn_qc_check_issue
			WHERE record_id = ? AND (followup_result IS NULL OR TRIM(followup_result) = '')
			""".trimIndent(),
			Int::class.javaObjectType,
			recordId,
		) ?: 0
	}

	/**
	 * 护理端自查待办：计划执行人本人、执行中、记录草稿、自查项且挂了证据表。
	 * 含已交齐证据的条目（可回看），直至检查提交。
	 */
	fun listSelfItemsByAssignee(assigneeEmpNo: String): List<QcCheckPlanJdbcRepository.SelfItemTodoRow> {
		val emp = assigneeEmpNo.trim()
		if (emp.isEmpty()) return emptyList()
		val sql = """
			SELECT s.id, s.record_id, s.item_id, s.result, s.score, s.remark, s.evidence_forms,
				i.content AS item_content, i.sort_order AS item_sort_order,
				p.id AS plan_id, p.plan_no, p.title AS plan_title, p.status AS plan_status, p.ward_code
			FROM lmn_qc_check_score s
			INNER JOIN lmn_qc_check_record r ON r.id = s.record_id
			INNER JOIN lmn_qc_check_plan p ON p.id = r.plan_id
			INNER JOIN lmn_qc_checklist_item i ON i.id = s.item_id
			WHERE UPPER(p.assignee_emp_no) = ?
				AND p.status = 'IN_PROGRESS'
				AND r.status = 'DRAFT'
				AND UPPER(IFNULL(i.item_role, 'INSPECT')) = 'SELF'
				AND s.evidence_forms IS NOT NULL
				AND TRIM(s.evidence_forms) <> ''
				AND TRIM(s.evidence_forms) <> '[]'
			ORDER BY p.planned_date DESC, p.id DESC, i.sort_order ASC, s.id ASC
		""".trimIndent()
		// 已交证条目仍返回（计划执行中可回看）；未交齐优先由前端排序。
		return jdbc.query(sql, { rs, _ ->
			QcCheckPlanJdbcRepository.SelfItemTodoRow(
				score = scores.mapScore(rs),
				itemContent = rs.getString("item_content") ?: "",
				itemSortOrder = rs.getInt("item_sort_order"),
				planId = rs.getLong("plan_id"),
				planNo = rs.getString("plan_no") ?: "",
				planTitle = rs.getString("plan_title") ?: "",
				planStatus = rs.getString("plan_status") ?: "",
				wardCode = rs.getString("ward_code"),
			)
		}, emp.uppercase())
	}

	fun listOpenByOwner(ownerEmpNo: String): List<QcCheckPlanJdbcRepository.IssueTodoRow> {
		val emp = ownerEmpNo.trim()
		if (emp.isEmpty()) return emptyList()
		val sql = """
			SELECT i.id, i.record_id, i.item_id, i.item_content, i.description, i.severity,
				i.owner_emp_no, i.owner_name, i.due_date, i.cure_no,
				i.evidence_forms, i.status,
				i.done_note, i.done_at,
				i.followup_result, i.followup_note, i.followup_emp_no, i.followup_name, i.followup_at,
				p.id AS plan_id, p.plan_no, p.title AS plan_title, p.status AS plan_status, p.ward_code
			FROM lmn_qc_check_issue i
			INNER JOIN lmn_qc_check_record r ON r.id = i.record_id
			INNER JOIN lmn_qc_check_plan p ON p.id = r.plan_id
			WHERE i.status = ${WorkStatus.PENDING}
				AND UPPER(i.owner_emp_no) = ?
				AND p.status = 'IMPROVING'
			ORDER BY i.update_time DESC, i.id DESC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapIssueTodo(rs) }, emp.uppercase())
	}

	/** 护理端「检查整改」台账：本人名下问题（可按问题状态筛），含已完成。 */
	fun listByOwner(ownerEmpNo: String, status: Int?): List<QcCheckPlanJdbcRepository.IssueTodoRow> {
		val emp = ownerEmpNo.trim()
		if (emp.isEmpty()) return emptyList()
		val args = mutableListOf<Any>(emp.uppercase())
		val sql = StringBuilder(
			"""
			SELECT i.id, i.record_id, i.item_id, i.item_content, i.description, i.severity,
				i.owner_emp_no, i.owner_name, i.due_date, i.cure_no,
				i.evidence_forms, i.status,
				i.done_note, i.done_at,
				i.followup_result, i.followup_note, i.followup_emp_no, i.followup_name, i.followup_at,
				p.id AS plan_id, p.plan_no, p.title AS plan_title, p.status AS plan_status, p.ward_code
			FROM lmn_qc_check_issue i
			INNER JOIN lmn_qc_check_record r ON r.id = i.record_id
			INNER JOIN lmn_qc_check_plan p ON p.id = r.plan_id
			WHERE UPPER(i.owner_emp_no) = ?
				AND p.status IN ('IMPROVING', 'CLOSED', 'DONE')
			""".trimIndent(),
		)
		if (status != null) {
			sql.append(" AND i.status = ?")
			args += status
		}
		// 未完成优先；同态按更新时间近→远
		sql.append(" ORDER BY (i.status = ${WorkStatus.DONE}), i.update_time DESC, i.id DESC")
		return jdbc.query(sql.toString(), { rs, _ -> mapIssueTodo(rs) }, *args.toTypedArray())
	}

	fun listOpenInScope(
		wardCodes: Collection<String>?,
		deptCodes: Collection<String>?,
		scopeAll: Boolean,
	): List<QcCheckPlanJdbcRepository.IssueTodoRow> {
		val sql = StringBuilder(
			"""
			SELECT i.id, i.record_id, i.item_id, i.item_content, i.description, i.severity,
				i.owner_emp_no, i.owner_name, i.due_date, i.cure_no,
				i.evidence_forms, i.status,
				i.done_note, i.done_at,
				i.followup_result, i.followup_note, i.followup_emp_no, i.followup_name, i.followup_at,
				p.id AS plan_id, p.plan_no, p.title AS plan_title, p.status AS plan_status, p.ward_code
			FROM lmn_qc_check_issue i
			INNER JOIN lmn_qc_check_record r ON r.id = i.record_id
			INNER JOIN lmn_qc_check_plan p ON p.id = r.plan_id
			WHERE i.status = ${WorkStatus.PENDING} AND p.status = 'IMPROVING'
			""".trimIndent(),
		)
		val args = mutableListOf<Any>()
		if (!scopeAll) {
			val wards = wardCodes?.map { it.trim().uppercase() }?.filter { it.isNotEmpty() }.orEmpty()
			val depts = deptCodes?.map { it.trim().uppercase() }?.filter { it.isNotEmpty() }.orEmpty()
			if (wards.isEmpty() && depts.isEmpty()) return emptyList()
			val parts = mutableListOf<String>()
			if (wards.isNotEmpty()) {
				parts += "UPPER(p.ward_code) IN (${wards.joinToString(",") { "?" }})"
				args.addAll(wards)
			}
			if (depts.isNotEmpty()) {
				parts += "UPPER(p.dept_code) IN (${depts.joinToString(",") { "?" }})"
				args.addAll(depts)
			}
			sql.append(" AND (").append(parts.joinToString(" OR ")).append(")")
		}
		sql.append(" ORDER BY i.update_time DESC, i.id DESC")
		return jdbc.query(sql.toString(), { rs, _ -> mapIssueTodo(rs) }, *args.toTypedArray())
	}

	fun deleteIssuesNotIn(recordId: Long, keepIds: Collection<Long>): List<Long> {
		val existing = listIssues(recordId).map { it.id }
		val remove = if (keepIds.isEmpty()) {
			existing
		} else {
			existing.filter { it !in keepIds }
		}
		if (remove.isEmpty()) return emptyList()
		if (keepIds.isEmpty()) {
			jdbc.update("DELETE FROM lmn_qc_check_issue WHERE record_id = ?", recordId)
		} else {
			val placeholders = keepIds.joinToString(",") { "?" }
			val args = mutableListOf<Any>(recordId)
			args.addAll(keepIds)
			jdbc.update(
				"DELETE FROM lmn_qc_check_issue WHERE record_id = ? AND id NOT IN ($placeholders)",
				*args.toTypedArray(),
			)
		}
		return remove
	}

	fun insertIssue(
		recordId: Long,
		itemId: Long?,
		itemContent: String?,
		description: String,
		severity: String,
		ownerEmpNo: String?,
		ownerName: String?,
		dueDate: LocalDate?,
		cureNo: String?,
		evidenceForms: String?,
		actor: AuditActor,
	): Long {
		return jdbc.insertWithIdentity(
			"""
			INSERT INTO lmn_qc_check_issue (
				record_id, item_id, item_content, description, severity,
				owner_emp_no, owner_name, due_date, cure_no,
				evidence_forms, status,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ${WorkStatus.PENDING}, ?, ?, ?)
			""".trimIndent(),
		) { ps ->
			ps.setLong(1, recordId)
			if (itemId == null) ps.setObject(2, null) else ps.setLong(2, itemId)
			ps.setString(3, itemContent)
			ps.setString(4, description)
			ps.setString(5, severity)
			ps.setString(6, ownerEmpNo)
			ps.setString(7, ownerName)
			if (dueDate == null) ps.setObject(8, null) else ps.setDate(8, java.sql.Date.valueOf(dueDate))
			ps.setString(9, cureNo)
			ps.setString(10, evidenceForms)
			ps.setTimestamp(11, Timestamp.from(actor.at))
			ps.setString(12, actor.empNo)
			ps.setString(13, actor.name)
		}
	}

	fun updateIssue(
		id: Long,
		itemId: Long?,
		itemContent: String?,
		description: String,
		severity: String,
		ownerEmpNo: String?,
		ownerName: String?,
		dueDate: LocalDate?,
		cureNo: String?,
		evidenceForms: String?,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_qc_check_issue
			SET item_id = ?, item_content = ?, description = ?, severity = ?,
				owner_emp_no = ?, owner_name = ?, due_date = ?, cure_no = ?,
				evidence_forms = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${WorkStatus.PENDING}
			""".trimIndent(),
			itemId,
			itemContent,
			description,
			severity,
			ownerEmpNo,
			ownerName,
			dueDate?.let { java.sql.Date.valueOf(it) },
			cureNo,
			evidenceForms,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun assignIssue(
		id: Long,
		ownerEmpNo: String,
		ownerName: String,
		dueDate: LocalDate?,
		cureNo: String?,
		evidenceForms: String?,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_qc_check_issue
			SET owner_emp_no = ?, owner_name = ?, due_date = ?, cure_no = ?,
				evidence_forms = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${WorkStatus.PENDING}
			""".trimIndent(),
			ownerEmpNo,
			ownerName,
			dueDate?.let { java.sql.Date.valueOf(it) },
			cureNo,
			evidenceForms,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun saveIssueEvidenceForms(id: Long, evidenceForms: String?, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_qc_check_issue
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

	fun markIssueDone(id: Long, doneNote: String?, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_qc_check_issue
			SET status = ${WorkStatus.DONE}, done_note = ?, done_at = ?, done_by = ?, done_name = ?,
				followup_result = NULL, followup_note = NULL,
				followup_emp_no = NULL, followup_name = NULL, followup_at = NULL,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${WorkStatus.PENDING}
			""".trimIndent(),
			doneNote,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	/** 无效打回：回到未完成，保留打回结论与原因，证据内容不删。 */
	fun reopenIssue(id: Long, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_qc_check_issue
			SET status = ${WorkStatus.PENDING}, done_note = NULL, done_at = NULL, done_by = NULL, done_name = NULL,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${WorkStatus.DONE}
			""".trimIndent(),
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun saveIssueFollowup(
		id: Long,
		result: String,
		note: String?,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_qc_check_issue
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

	private fun mapIssue(rs: ResultSet): QcCheckPlanJdbcRepository.IssueRow {
		val itemId = rs.getLong("item_id")
		val itemIdVal = if (rs.wasNull()) null else itemId
		return QcCheckPlanJdbcRepository.IssueRow(
			id = rs.getLong("id"),
			recordId = rs.getLong("record_id"),
			itemId = itemIdVal,
			itemContent = rs.getString("item_content"),
			description = rs.getString("description"),
			severity = rs.getString("severity"),
			ownerEmpNo = rs.getString("owner_emp_no"),
			ownerName = rs.getString("owner_name"),
			dueDate = rs.getDate("due_date")?.toLocalDate(),
			cureNo = rs.getString("cure_no"),
			evidenceForms = rs.getString("evidence_forms"),
			status = rs.getInt("status"),
			doneNote = rs.getString("done_note"),
			doneAt = rs.getTimestamp("done_at")?.toInstant(),
			followupResult = rs.getString("followup_result"),
			followupNote = rs.getString("followup_note"),
			followupEmpNo = rs.getString("followup_emp_no"),
			followupName = rs.getString("followup_name"),
			followupAt = rs.getTimestamp("followup_at")?.toInstant()?.takeIf { it.epochSecond > 0 },
		)
	}

	private fun mapIssueTodo(rs: ResultSet): QcCheckPlanJdbcRepository.IssueTodoRow {
		return QcCheckPlanJdbcRepository.IssueTodoRow(
			issue = mapIssue(rs),
			planId = rs.getLong("plan_id"),
			planNo = rs.getString("plan_no"),
			planTitle = rs.getString("plan_title"),
			planStatus = rs.getString("plan_status"),
			wardCode = rs.getString("ward_code"),
		)
	}
}