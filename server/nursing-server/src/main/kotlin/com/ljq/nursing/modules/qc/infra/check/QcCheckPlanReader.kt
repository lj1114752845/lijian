package com.ljq.nursing.modules.qc.infra.check

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.qc.infra.QcCheckPlanJdbcRepository
import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Date
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 检查计划与记录读写（行契约仍在 [QcCheckPlanJdbcRepository]）。 */
@Repository
class QcCheckPlanReader(
	private val jdbc: JdbcTemplate,
) {
	fun nextPlanNo(now: Instant = Instant.now()): String {
		val day = LocalDate.ofInstant(now, ZoneId.of("Asia/Shanghai"))
		val prefix = "CP" + day.format(DateTimeFormatter.BASIC_ISO_DATE)
		return nextDailyNo("plan_no", prefix)
	}

	/** 同批下发多病区共享。 */
	fun nextBatchNo(now: Instant = Instant.now()): String {
		val day = LocalDate.ofInstant(now, ZoneId.of("Asia/Shanghai"))
		val prefix = "CB" + day.format(DateTimeFormatter.BASIC_ISO_DATE)
		return nextDailyNo("batch_no", prefix)
	}

	private fun nextDailyNo(column: String, prefix: String): String {
		val like = "$prefix%"
		val max = jdbc.query(
			"SELECT $column FROM lmn_qc_check_plan WHERE $column LIKE ? ORDER BY $column DESC LIMIT 1",
			{ rs, _ -> rs.getString(1) },
			like,
		).firstOrNull()
		val seq = if (max != null && max.length >= prefix.length + 4) {
			max.substring(prefix.length).toIntOrNull()?.plus(1) ?: 1
		} else {
			1
		}
		if (seq !in 1..9999) {
			throw BizException.badRequest("当日序号已满（$prefix 超过 9999），请改发号机制后再试")
		}
		return prefix + seq.toString().padStart(4, '0')
	}

	fun list(
		status: String?,
		wardCodes: Collection<String>?,
		deptCodes: Collection<String>?,
		scopeAll: Boolean,
	): List<QcCheckPlanJdbcRepository.PlanRow> {
		val sql = StringBuilder(
			"""
			SELECT id, plan_no, batch_no, checklist_id, title, ward_code, dept_code, planned_date,
				assignee_emp_no, assignee_name, status, remark, create_time, update_time
			FROM lmn_qc_check_plan
			WHERE 1=1
			""".trimIndent(),
		)
		val args = mutableListOf<Any>()
		if (!status.isNullOrBlank()) {
			sql.append(" AND status = ?")
			args += status.trim().uppercase()
		}
		if (!scopeAll) {
			val wards = wardCodes?.map { it.trim().uppercase() }?.filter { it.isNotEmpty() }.orEmpty()
			val depts = deptCodes?.map { it.trim().uppercase() }?.filter { it.isNotEmpty() }.orEmpty()
			if (wards.isEmpty() && depts.isEmpty()) {
				return emptyList()
			}
			val parts = mutableListOf<String>()
			if (wards.isNotEmpty()) {
				parts += "UPPER(ward_code) IN (${wards.joinToString(",") { "?" }})"
				args.addAll(wards)
			}
			if (depts.isNotEmpty()) {
				parts += "UPPER(dept_code) IN (${depts.joinToString(",") { "?" }})"
				args.addAll(depts)
			}
			sql.append(" AND (").append(parts.joinToString(" OR ")).append(")")
		}
		// 待办/进行中置顶，其余按计划日近→远（勿用 trimIndent 多行：会吃掉 ORDER 前空格，粘成 1=1ORDER）
		sql.append(
			" ORDER BY CASE WHEN status IN ('PLANNED','IN_PROGRESS','IMPROVING') THEN 0 ELSE 1 END," +
				" planned_date DESC, id DESC",
		)
		return jdbc.query(sql.toString(), { rs, _ -> mapPlan(rs) }, *args.toTypedArray())
	}

	fun findById(id: Long): QcCheckPlanJdbcRepository.PlanRow? {
		val sql = """
			SELECT id, plan_no, batch_no, checklist_id, title, ward_code, dept_code, planned_date,
				assignee_emp_no, assignee_name, status, remark, create_time, update_time
			FROM lmn_qc_check_plan WHERE id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapPlan(rs) }, id).firstOrNull()
	}

	/** 同一检查组（批次号）下的全部计划，按 id 升序。 */
	fun listByBatchNo(batchNo: String): List<QcCheckPlanJdbcRepository.PlanRow> {
		val key = batchNo.trim()
		if (key.isEmpty()) return emptyList()
		val sql = """
			SELECT id, plan_no, batch_no, checklist_id, title, ward_code, dept_code, planned_date,
				assignee_emp_no, assignee_name, status, remark, create_time, update_time
			FROM lmn_qc_check_plan
			WHERE batch_no = ?
			ORDER BY id ASC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapPlan(rs) }, key)
	}

	fun insert(
		planNo: String,
		batchNo: String?,
		checklistId: Long,
		title: String,
		wardCode: String?,
		deptCode: String?,
		plannedDate: LocalDate,
		assigneeEmpNo: String?,
		assigneeName: String?,
		status: String,
		remark: String?,
		actor: AuditActor,
	): Long {
		return jdbc.insertWithIdentity(
			"""
			INSERT INTO lmn_qc_check_plan (
				plan_no, batch_no, checklist_id, title, ward_code, dept_code, planned_date,
				assignee_emp_no, assignee_name, status, remark,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
			""".trimIndent(),
		) { ps ->
			ps.setString(1, planNo)
			ps.setString(2, batchNo)
			ps.setLong(3, checklistId)
			ps.setString(4, title)
			ps.setString(5, wardCode)
			ps.setString(6, deptCode)
			ps.setDate(7, Date.valueOf(plannedDate))
			ps.setString(8, assigneeEmpNo)
			ps.setString(9, assigneeName)
			ps.setString(10, status)
			ps.setString(11, remark)
			ps.setTimestamp(12, Timestamp.from(actor.at))
			ps.setString(13, actor.empNo)
			ps.setString(14, actor.name)
		}
	}

	fun updateMeta(
		id: Long,
		checklistId: Long,
		title: String,
		wardCode: String?,
		deptCode: String?,
		plannedDate: LocalDate,
		assigneeEmpNo: String?,
		assigneeName: String?,
		remark: String?,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_qc_check_plan
			SET checklist_id = ?, title = ?, ward_code = ?, dept_code = ?, planned_date = ?,
				assignee_emp_no = ?, assignee_name = ?, remark = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			checklistId,
			title,
			wardCode,
			deptCode,
			Date.valueOf(plannedDate),
			assigneeEmpNo,
			assigneeName,
			remark,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun updateStatus(id: Long, status: String, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_qc_check_plan
			SET status = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			status,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun findRecordByPlanId(planId: Long): QcCheckPlanJdbcRepository.RecordRow? {
		val sql = """
			SELECT id, plan_id, checklist_id, status, score_got, score_max, summary,
				checker_emp_no, checker_name, checked_at
			FROM lmn_qc_check_record WHERE plan_id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRecord(rs) }, planId).firstOrNull()
	}

	fun findRecordsByPlanIds(planIds: Collection<Long>): List<QcCheckPlanJdbcRepository.RecordRow> {
		val keys = planIds.distinct()
		if (keys.isEmpty()) return emptyList()
		val placeholders = keys.joinToString(",") { "?" }
		val sql = """
			SELECT id, plan_id, checklist_id, status, score_got, score_max, summary,
				checker_emp_no, checker_name, checked_at
			FROM lmn_qc_check_record
			WHERE plan_id IN ($placeholders)
			ORDER BY plan_id ASC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRecord(rs) }, *keys.toTypedArray())
	}

	fun findRecordById(id: Long): QcCheckPlanJdbcRepository.RecordRow? {
		val sql = """
			SELECT id, plan_id, checklist_id, status, score_got, score_max, summary,
				checker_emp_no, checker_name, checked_at
			FROM lmn_qc_check_record WHERE id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRecord(rs) }, id).firstOrNull()
	}

	fun insertRecord(
		planId: Long,
		checklistId: Long,
		status: String,
		actor: AuditActor,
	): Long {
		return jdbc.insertWithIdentity(
			"""
			INSERT INTO lmn_qc_check_record (
				plan_id, checklist_id, status, score_got, score_max,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, 0, 0, ?, ?, ?)
			""".trimIndent(),
		) { ps ->
			ps.setLong(1, planId)
			ps.setLong(2, checklistId)
			ps.setString(3, status)
			ps.setTimestamp(4, Timestamp.from(actor.at))
			ps.setString(5, actor.empNo)
			ps.setString(6, actor.name)
		}
	}

	fun updateRecordDraft(
		id: Long,
		summary: String?,
		scoreGot: Int,
		scoreMax: Int,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_qc_check_record
			SET summary = ?, score_got = ?, score_max = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			summary,
			scoreGot,
			scoreMax,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun submitRecord(
		id: Long,
		summary: String?,
		scoreGot: Int,
		scoreMax: Int,
		checkerEmpNo: String,
		checkerName: String,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_qc_check_record
			SET status = 'SUBMITTED', summary = ?, score_got = ?, score_max = ?,
				checker_emp_no = ?, checker_name = ?, checked_at = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			summary,
			scoreGot,
			scoreMax,
			checkerEmpNo,
			checkerName,
			Timestamp.from(actor.at),
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	private fun mapPlan(rs: ResultSet) = QcCheckPlanJdbcRepository.PlanRow(
		id = rs.getLong("id"),
		planNo = rs.getString("plan_no"),
		batchNo = rs.getString("batch_no"),
		checklistId = rs.getLong("checklist_id"),
		title = rs.getString("title"),
		wardCode = rs.getString("ward_code"),
		deptCode = rs.getString("dept_code"),
		plannedDate = rs.getDate("planned_date").toLocalDate(),
		assigneeEmpNo = rs.getString("assignee_emp_no"),
		assigneeName = rs.getString("assignee_name"),
		status = rs.getString("status"),
		remark = rs.getString("remark"),
		createTime = rs.getTimestamp("create_time")?.toInstant(),
		updateTime = rs.getTimestamp("update_time")?.toInstant(),
	)

	private fun mapRecord(rs: ResultSet) = QcCheckPlanJdbcRepository.RecordRow(
		id = rs.getLong("id"),
		planId = rs.getLong("plan_id"),
		checklistId = rs.getLong("checklist_id"),
		status = rs.getString("status"),
		scoreGot = rs.getInt("score_got"),
		scoreMax = rs.getInt("score_max"),
		summary = rs.getString("summary"),
		checkerEmpNo = rs.getString("checker_emp_no"),
		checkerName = rs.getString("checker_name"),
		checkedAt = rs.getTimestamp("checked_at")?.toInstant(),
	)
}