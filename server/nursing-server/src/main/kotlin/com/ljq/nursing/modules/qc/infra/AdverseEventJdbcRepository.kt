package com.ljq.nursing.modules.qc.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Repository
class AdverseEventJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	/** 交班关注项只读快照：不带质控业务语义，供跨模块按窗口取数。 */
	data class FocusRow(
		val eventNo: String?,
		val occurredAt: LocalDateTime?,
		val title: String,
		val severity: String,
		val cureNo: String?,
		val patientName: String?,
		val bedNo: String?,
		val visitId: Long?,
	)

	data class Row(
		val id: Long,
		val eventNo: String,
		val eventType: String,
		val severity: String,
		val occurrenceKind: String,
		val status: String,
		val occurredAt: Instant,
		val wardCode: String?,
		val deptCode: String?,
		val cureNo: String?,
		val patientName: String?,
		val bedNo: String?,
		val title: String,
		val description: String,
		val immediateAction: String?,
		val reviewComment: String?,
		val sourceSheetCode: String?,
		val sourceRecordId: String?,
		val reporterEmpNo: String,
		val reporterName: String,
		val reviewerEmpNo: String?,
		val reviewerName: String?,
		val submittedAt: Instant?,
		val closedAt: Instant?,
		val createTime: Instant?,
		val updateTime: Instant?,
	)

	private val selectCols = """
		id, event_no, event_type, severity, occurrence_kind, status, occurred_at,
		ward_code, dept_code, cure_no, patient_name, bed_no,
		title, description, immediate_action, review_comment,
		source_sheet_code, source_record_id,
		reporter_emp_no, reporter_name, reviewer_emp_no, reviewer_name,
		submitted_at, closed_at, create_time, update_time
	""".trimIndent()

	/** 不良事件：occurred_at 落在窗口，排除拟稿。交班关注项读取入口。 */
	fun findFocusEvents(
		wardCodes: List<String>,
		from: LocalDateTime,
		to: LocalDateTime,
	): List<FocusRow> {
		if (wardCodes.isEmpty()) return emptyList()
		val ph = wardCodes.joinToString(",") { "?" }
		val sql = """
			SELECT e.event_no, e.title, e.severity, e.cure_no,
				e.bed_no, e.patient_name, e.occurred_at,
				v.id AS visit_id
			FROM lmn_qc_adverse_event e
			LEFT JOIN lmn_visit v ON v.cure_no = e.cure_no
			WHERE e.ward_code IN ($ph)
				AND e.status <> 'DRAFT'
				AND e.occurred_at >= ? AND e.occurred_at < ?
			ORDER BY e.occurred_at DESC
		""".trimIndent()
		return jdbc.query(
			sql,
			{ rs, _ ->
				FocusRow(
					eventNo = rs.getString("event_no"),
					occurredAt = rs.getTimestamp("occurred_at")?.toLocalDateTime(),
					title = rs.getString("title")?.trim().orEmpty(),
					severity = rs.getString("severity")?.trim().orEmpty(),
					cureNo = rs.getString("cure_no"),
					patientName = rs.getString("patient_name"),
					bedNo = rs.getString("bed_no"),
					visitId = rs.getLong("visit_id").takeIf { it > 0 },
				)
			},
			*wardCodes.toTypedArray(), Timestamp.valueOf(from), Timestamp.valueOf(to),
		)
	}

	fun findById(id: Long): Row? {
		val sql = """
			SELECT $selectCols
			FROM lmn_qc_adverse_event
			WHERE id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRow(rs) }, id).firstOrNull()
	}

	fun findBySourceRecordId(sourceRecordId: String): Row? {
		val key = sourceRecordId.trim()
		if (key.isEmpty()) return null
		val sql = """
			SELECT $selectCols
			FROM lmn_qc_adverse_event
			WHERE source_record_id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRow(rs) }, key).firstOrNull()
	}

	fun listByReporter(reporterEmpNo: String, status: String?): List<Row> {
		val emp = reporterEmpNo.trim()
		if (emp.isEmpty()) return emptyList()
		val sql = StringBuilder(
			"""
			SELECT $selectCols
			FROM lmn_qc_adverse_event
			WHERE UPPER(reporter_emp_no) = ?
			""".trimIndent(),
		)
		val args = ArrayList<Any?>()
		args += emp.uppercase()
		if (!status.isNullOrBlank()) {
			sql.append(" AND status = ?")
			args += status.trim()
		}
		// 已退回等需本人处理置顶，其余发生时间近→远（勿用 trimIndent 多行：会吃掉 ORDER 前空格）
		sql.append(
			" ORDER BY CASE WHEN status = 'RETURNED' THEN 0" +
				" WHEN status IN ('SUBMITTED','ANALYZING','IMPROVING') THEN 1" +
				" ELSE 2 END, occurred_at DESC, id DESC",
		)
		return jdbc.query(sql.toString(), { rs, _ -> mapRow(rs) }, *args.toTypedArray())
	}

	fun list(
		status: String?,
		eventType: String?,
		occurrenceKind: String?,
		wardCodes: Collection<String>?,
		deptCodes: Collection<String>?,
		scopeAll: Boolean,
	): List<Row> {
		val sql = StringBuilder(
			"""
			SELECT $selectCols
			FROM lmn_qc_adverse_event
			WHERE 1 = 1
			""".trimIndent(),
		)
		val args = ArrayList<Any?>()
		if (!status.isNullOrBlank()) {
			sql.append(" AND status = ?")
			args += status
		}
		if (!eventType.isNullOrBlank()) {
			sql.append(" AND event_type = ?")
			args += eventType
		}
		if (!occurrenceKind.isNullOrBlank()) {
			sql.append(" AND occurrence_kind = ?")
			args += occurrenceKind
		}
		if (!scopeAll) {
			val wards = wardCodes.orEmpty().filter { it.isNotBlank() }
			val depts = deptCodes.orEmpty().filter { it.isNotBlank() }
			if (wards.isEmpty() && depts.isEmpty()) {
				return emptyList()
			}
			val parts = ArrayList<String>()
			if (wards.isNotEmpty()) {
				parts += "UPPER(ward_code) IN (${wards.joinToString(",") { "?" }})"
				args.addAll(wards.map { it.uppercase() })
			}
			if (depts.isNotEmpty()) {
				parts += "UPPER(dept_code) IN (${depts.joinToString(",") { "?" }})"
				args.addAll(depts.map { it.uppercase() })
			}
			sql.append(" AND (").append(parts.joinToString(" OR ")).append(")")
		}
		// 未结案优先，其余发生时间近→远（本病区台账 / 质控工作台同源；勿用 trimIndent 多行）
		sql.append(
			" ORDER BY CASE WHEN status = 'CLOSED' THEN 1 ELSE 0 END," +
				" occurred_at DESC, id DESC",
		)
		return jdbc.query(sql.toString(), { rs, _ -> mapRow(rs) }, *args.toTypedArray())
	}

	fun nextEventNo(now: Instant = Instant.now()): String {
		val day = LocalDate.ofInstant(now, ZoneId.of("Asia/Shanghai"))
		val prefix = "AE" + day.format(DateTimeFormatter.BASIC_ISO_DATE)
		val like = "$prefix%"
		val max = jdbc.query(
			"SELECT event_no FROM lmn_qc_adverse_event WHERE event_no LIKE ? ORDER BY event_no DESC LIMIT 1",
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

	fun insert(
		eventNo: String,
		eventType: String,
		severity: String,
		occurrenceKind: String,
		status: String,
		occurredAt: Instant,
		wardCode: String?,
		deptCode: String?,
		cureNo: String?,
		patientName: String?,
		bedNo: String?,
		title: String,
		description: String,
		immediateAction: String?,
		sourceSheetCode: String? = null,
		sourceRecordId: String? = null,
		reporterEmpNo: String,
		reporterName: String,
		submittedAt: Instant?,
		actor: AuditActor,
	): Long {
		val sql = """
			INSERT INTO lmn_qc_adverse_event (
				event_no, event_type, severity, occurrence_kind, status, occurred_at,
				ward_code, dept_code, cure_no, patient_name, bed_no,
				title, description, immediate_action,
				source_sheet_code, source_record_id,
				reporter_emp_no, reporter_name, submitted_at,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
		""".trimIndent()
		return jdbc.insertWithIdentity(sql) { ps ->
			ps.setString(1, eventNo)
			ps.setString(2, eventType)
			ps.setString(3, severity)
			ps.setString(4, occurrenceKind)
			ps.setString(5, status)
			ps.setTimestamp(6, Timestamp.from(occurredAt))
			ps.setString(7, wardCode)
			ps.setString(8, deptCode)
			ps.setString(9, cureNo)
			ps.setString(10, patientName)
			ps.setString(11, bedNo)
			ps.setString(12, title)
			ps.setString(13, description)
			ps.setString(14, immediateAction)
			ps.setString(15, sourceSheetCode)
			ps.setString(16, sourceRecordId)
			ps.setString(17, reporterEmpNo)
			ps.setString(18, reporterName)
			ps.setTimestamp(19, submittedAt?.let { Timestamp.from(it) })
			ps.setTimestamp(20, Timestamp.from(actor.at))
			ps.setString(21, actor.empNo)
			ps.setString(22, actor.name)
		}
	}

	fun updateContent(
		id: Long,
		eventType: String,
		severity: String,
		occurrenceKind: String,
		occurredAt: Instant,
		wardCode: String?,
		deptCode: String?,
		cureNo: String?,
		patientName: String?,
		bedNo: String?,
		title: String,
		description: String,
		immediateAction: String?,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_qc_adverse_event
			SET event_type = ?, severity = ?, occurrence_kind = ?, occurred_at = ?,
				ward_code = ?, dept_code = ?, cure_no = ?, patient_name = ?, bed_no = ?,
				title = ?, description = ?, immediate_action = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			eventType,
			severity,
			occurrenceKind,
			Timestamp.from(occurredAt),
			wardCode,
			deptCode,
			cureNo,
			patientName,
			bedNo,
			title,
			description,
			immediateAction,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun updateStatus(
		id: Long,
		status: String,
		reviewComment: String?,
		reviewerEmpNo: String?,
		reviewerName: String?,
		submittedAt: Instant?,
		closedAt: Instant?,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_qc_adverse_event
			SET status = ?,
				review_comment = ?,
				reviewer_emp_no = ?,
				reviewer_name = ?,
				submitted_at = COALESCE(?, submitted_at),
				closed_at = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			status,
			reviewComment,
			reviewerEmpNo,
			reviewerName,
			submittedAt?.let { Timestamp.from(it) },
			closedAt?.let { Timestamp.from(it) },
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	private fun mapRow(rs: ResultSet): Row {
		return Row(
			id = rs.getLong("id"),
			eventNo = rs.getString("event_no"),
			eventType = rs.getString("event_type"),
			severity = rs.getString("severity"),
			occurrenceKind = rs.getString("occurrence_kind"),
			status = rs.getString("status"),
			occurredAt = rs.getTimestamp("occurred_at").toInstant(),
			wardCode = rs.getString("ward_code"),
			deptCode = rs.getString("dept_code"),
			cureNo = rs.getString("cure_no"),
			patientName = rs.getString("patient_name"),
			bedNo = rs.getString("bed_no"),
			title = rs.getString("title"),
			description = rs.getString("description"),
			immediateAction = rs.getString("immediate_action"),
			reviewComment = rs.getString("review_comment"),
			sourceSheetCode = rs.getString("source_sheet_code"),
			sourceRecordId = rs.getString("source_record_id"),
			reporterEmpNo = rs.getString("reporter_emp_no"),
			reporterName = rs.getString("reporter_name"),
			reviewerEmpNo = rs.getString("reviewer_emp_no"),
			reviewerName = rs.getString("reviewer_name"),
			submittedAt = readInstant(rs, "submitted_at"),
			closedAt = readInstant(rs, "closed_at"),
			createTime = readInstant(rs, "create_time"),
			updateTime = readInstant(rs, "update_time"),
		)
	}

	private fun readInstant(rs: ResultSet, col: String): Instant? {
		val ts = rs.getTimestamp(col) ?: return null
		if (rs.wasNull()) return null
		val instant = ts.toInstant()
		return if (instant.epochSecond <= 0L) null else instant
	}
}
