package com.ljq.nursing.modules.qc.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.visit.VisitStatuses
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.support.GeneratedKeyHolder
import org.springframework.stereotype.Repository
import java.sql.Date
import java.sql.ResultSet
import java.sql.Statement
import java.sql.Timestamp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Repository
class QcRiskCaseJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	private val zone = ZoneId.of("Asia/Shanghai")

	data class Row(
		val id: Long,
		val caseNo: String,
		val riskCode: String,
		val riskName: String?,
		val riskLevel: String,
		val status: String,
		val source: String,
		val cureNo: String,
		val visitId: Long?,
		val wardCode: String?,
		val deptCode: String?,
		val patientName: String?,
		val bedNo: String?,
		val ownerEmpNo: String?,
		val ownerName: String?,
		val enrolledAt: Instant,
		val latestAssessRecordId: String?,
		val latestAssessAt: Instant?,
		val latestAssessSubmittedAt: Instant?,
		val clearedAt: Instant?,
		val clearReason: String?,
		val clearNote: String?,
		val remark: String?,
		val reopenCount: Int,
		val lastReopenedAt: Instant?,
		val createTime: Instant,
		val updateTime: Instant?,
	)

	companion object {
		/** 个案列 + 就诊联查姓名/床号（不落库镜像）。 */
		private val CASE_COLS = """
			c.id, c.case_no, c.risk_code, c.risk_name, c.risk_level, c.status, c.source,
			c.cure_no, c.visit_id, c.ward_code, c.dept_code,
			p.name AS patient_name, v.bed_no AS bed_no,
			c.owner_emp_no, c.owner_name, c.enrolled_at, c.latest_assess_record_id, c.latest_assess_at,
			c.latest_assess_submitted_at, c.cleared_at, c.clear_reason, c.clear_note, c.remark,
			c.reopen_count, c.last_reopened_at, c.create_time, c.update_time
		""".trimIndent()

		private val CASE_FROM = """
			FROM lmn_qc_risk_case c
			LEFT JOIN lmn_visit v ON v.cure_no = c.cure_no
			LEFT JOIN lmn_patient p ON p.patient_id = v.patient_id
		""".trimIndent()
	}

	data class VisitSnapshot(
		val visitId: Long,
		val cureNo: String,
		val patientId: String?,
		val wardCode: String?,
		val deptCode: String?,
		val patientName: String?,
		val bedNo: String?,
		val dutyNurseEmpNo: String?,
		val dutyNurseName: String?,
	)

	fun findById(id: Long): Row? {
		val sql = "SELECT $CASE_COLS $CASE_FROM WHERE c.id = ?"
		return jdbc.query(sql, { rs, _ -> mapRow(rs) }, id).firstOrNull()
	}

	/** 事务内锁个案行，串行化同单追加措施（防多端并发双开）。 */
	fun lockById(id: Long): Boolean =
		jdbc.query(
			"SELECT id FROM lmn_qc_risk_case WHERE id = ? FOR UPDATE",
			{ rs, _ -> rs.getLong(1) },
			id,
		).isNotEmpty()

	fun lockVisitStatus(cureNo: String): String? =
		jdbc.query(
			"SELECT status FROM lmn_visit WHERE cure_no = ? LIMIT 1 FOR UPDATE",
			{ rs, _ -> rs.getString("status") },
			cureNo.trim(),
		).firstOrNull()

	fun findActive(cureNo: String, riskCode: String): Row? {
		val sql = """
			SELECT $CASE_COLS $CASE_FROM
			WHERE c.cure_no = ? AND c.risk_code = ? AND c.status = 'ACTIVE'
			ORDER BY c.id DESC LIMIT 1
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRow(rs) }, cureNo.trim(), riskCode.trim().uppercase()).firstOrNull()
	}

	/** 同就诊同风险最近一条已转归个案（取消不纳入，不可重开）。 */
	fun findLatestCleared(cureNo: String, riskCode: String): Row? {
		val sql = """
			SELECT $CASE_COLS $CASE_FROM
			WHERE c.cure_no = ? AND c.risk_code = ? AND c.status = 'CLEARED'
			ORDER BY c.cleared_at DESC, c.id DESC
			LIMIT 1
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRow(rs) }, cureNo.trim(), riskCode.trim().uppercase()).firstOrNull()
	}

	fun list(
		status: String?,
		riskCode: String?,
		wardCodes: Collection<String>?,
		deptCodes: Collection<String>?,
		scopeAll: Boolean,
	): List<Row> {
		val sql = StringBuilder(
			"""
			SELECT $CASE_COLS
			$CASE_FROM WHERE 1=1
			""".trimIndent(),
		)
		val args = ArrayList<Any?>()
		if (!status.isNullOrBlank()) {
			sql.append(" AND c.status = ?")
			args += status.trim().uppercase()
		}
		if (!riskCode.isNullOrBlank()) {
			sql.append(" AND c.risk_code = ?")
			args += riskCode.trim().uppercase()
		}
		if (!scopeAll) {
			val wards = wardCodes.orEmpty().filter { it.isNotBlank() }
			val depts = deptCodes.orEmpty().filter { it.isNotBlank() }
			if (wards.isEmpty() && depts.isEmpty()) return emptyList()
			val parts = ArrayList<String>()
			if (wards.isNotEmpty()) {
				parts += "c.ward_code IN (${wards.joinToString(",") { "?" }})"
				args.addAll(wards.map { it.trim() })
			}
			if (depts.isNotEmpty()) {
				parts += "c.dept_code IN (${depts.joinToString(",") { "?" }})"
				args.addAll(depts.map { it.trim() })
			}
			sql.append(" AND (").append(parts.joinToString(" OR ")).append(")")
		}
		sql.append(" ORDER BY (c.status = 'ACTIVE') DESC, c.enrolled_at DESC, c.id DESC")
		return jdbc.query(sql.toString(), { rs, _ -> mapRow(rs) }, *args.toTypedArray())
	}

	fun nextCaseNo(prefix: String): String {
		val like = "$prefix%"
		val last = jdbc.query(
			"SELECT case_no FROM lmn_qc_risk_case WHERE case_no LIKE ? ORDER BY case_no DESC LIMIT 1",
			{ rs, _ -> rs.getString("case_no") },
			like,
		).firstOrNull()
		val seq = last?.removePrefix(prefix)?.toIntOrNull()?.plus(1) ?: 1
		if (seq !in 1..9999) {
			throw BizException.badRequest("当日序号已满（$prefix 超过 9999），请改发号机制后再试")
		}
		return prefix + seq.toString().padStart(4, '0')
	}

	fun findVisitSnapshot(cureNo: String, onBedOnly: Boolean = true): VisitSnapshot? {
		val onBed = VisitStatuses.onBedStatusCodes()
		val placeholders = onBed.joinToString(",") { "?" }
		val sql = """
			SELECT v.id AS visit_id, v.cure_no, v.patient_id, v.ward_code, v.dept_code, v.bed_no,
				v.duty_nurse_emp_no, v.duty_nurse_name, p.name AS patient_name
			FROM lmn_visit v
			LEFT JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE v.cure_no = ?
			${if (onBedOnly) "AND v.status IN ($placeholders)" else ""}
			LIMIT 1
		""".trimIndent()
		val args = ArrayList<Any?>()
		args += cureNo.trim()
		if (onBedOnly) args.addAll(onBed)
		return jdbc.query(sql, { rs, _ ->
			VisitSnapshot(
				visitId = rs.getLong("visit_id"),
				cureNo = rs.getString("cure_no"),
				patientId = rs.getString("patient_id"),
				wardCode = rs.getString("ward_code"),
				deptCode = rs.getString("dept_code"),
				patientName = rs.getString("patient_name"),
				bedNo = rs.getString("bed_no"),
				dutyNurseEmpNo = rs.getString("duty_nurse_emp_no"),
				dutyNurseName = rs.getString("duty_nurse_name"),
			)
		}, *args.toTypedArray()).firstOrNull()
	}

	fun listActiveByCureNo(cureNo: String): List<Row> {
		val sql = """
			SELECT $CASE_COLS $CASE_FROM
			WHERE c.cure_no = ? AND c.status = 'ACTIVE'
			ORDER BY c.id ASC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRow(rs) }, cureNo.trim())
	}

	fun listActiveByCureNoForUpdate(cureNo: String): List<Row> =
		jdbc.query(
			"""
			SELECT $CASE_COLS $CASE_FROM
			WHERE c.cure_no = ? AND c.status = 'ACTIVE'
			ORDER BY c.id ASC FOR UPDATE
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			cureNo.trim(),
		)

	fun activeKey(cureNo: String, riskCode: String): String =
		"${cureNo.trim()}#${riskCode.trim().uppercase()}"

	fun insert(
		caseNo: String,
		riskCode: String,
		riskName: String?,
		riskLevel: String,
		source: String,
		cureNo: String,
		visitId: Long?,
		wardCode: String?,
		deptCode: String?,
		ownerEmpNo: String?,
		ownerName: String?,
		remark: String?,
		actor: AuditActor,
	): Long {
		val key = GeneratedKeyHolder()
		jdbc.update({ con ->
			val ps = con.prepareStatement(
				"""
				INSERT INTO lmn_qc_risk_case (
					case_no, risk_code, risk_name, risk_level, status, source,
					cure_no, visit_id, ward_code, dept_code,
					owner_emp_no, owner_name, enrolled_at, remark, active_key,
					create_time, create_by, create_name
				) VALUES (?, ?, ?, ?, 'ACTIVE', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
				""".trimIndent(),
				Statement.RETURN_GENERATED_KEYS,
			)
			var i = 1
			ps.setString(i++, caseNo)
			ps.setString(i++, riskCode)
			ps.setString(i++, riskName)
			ps.setString(i++, riskLevel)
			ps.setString(i++, source)
			ps.setString(i++, cureNo)
			if (visitId != null) ps.setLong(i++, visitId) else ps.setObject(i++, null)
			ps.setString(i++, wardCode)
			ps.setString(i++, deptCode)
			ps.setString(i++, ownerEmpNo)
			ps.setString(i++, ownerName)
			ps.setTimestamp(i++, Timestamp.from(actor.at))
			ps.setString(i++, remark)
			ps.setString(i++, activeKey(cureNo, riskCode))
			ps.setTimestamp(i++, Timestamp.from(actor.at))
			ps.setString(i++, actor.empNo)
			ps.setString(i, actor.name)
			ps
		}, key)
		return key.key?.toLong() ?: error("insert risk case failed")
	}

	/** @return 影响行数 */
	fun clear(
		id: Long,
		clearReason: String,
		clearNote: String?,
		actor: AuditActor,
	): Int =
		jdbc.update(
			"""
			UPDATE lmn_qc_risk_case
			SET status = 'CLEARED', cleared_at = ?, clear_reason = ?, clear_note = ?,
				active_key = NULL,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = 'ACTIVE'
			""".trimIndent(),
			Timestamp.from(actor.at),
			clearReason,
			clearNote,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)

	/** @return 影响行数 */
	fun cancel(id: Long, actor: AuditActor): Int =
		jdbc.update(
			"""
			UPDATE lmn_qc_risk_case
			SET status = 'CANCELLED', active_key = NULL,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = 'ACTIVE'
			""".trimIndent(),
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)

	/**
	 * 转归个案再入监：恢复 ACTIVE、清空转归字段、reopen_count+1。
	 * @return 影响行数
	 */
	fun reopenFromCleared(
		id: Long,
		riskCode: String,
		riskLevel: String,
		source: String,
		visit: VisitSnapshot,
		ownerEmpNo: String?,
		ownerName: String?,
		actor: AuditActor,
	): Int =
		jdbc.update(
			"""
			UPDATE lmn_qc_risk_case
			SET status = 'ACTIVE',
				risk_level = ?,
				source = ?,
				visit_id = ?,
				ward_code = ?,
				dept_code = ?,
				owner_emp_no = ?,
				owner_name = ?,
				cleared_at = NULL,
				clear_reason = NULL,
				clear_note = NULL,
				active_key = ?,
				reopen_count = reopen_count + 1,
				last_reopened_at = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = 'CLEARED'
			""".trimIndent(),
			riskLevel,
			source,
			visit.visitId,
			visit.wardCode,
			visit.deptCode,
			ownerEmpNo,
			ownerName,
			activeKey(visit.cureNo, riskCode),
			Timestamp.from(actor.at),
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)

	/** 按评估时间、提交时间、记录 ID 推进当前批次；调用方持有个案行锁。 */
	fun advanceAssessment(
		id: Long,
		recordId: String,
		assessedAt: Instant,
		submittedAt: Instant,
		actor: AuditActor,
	): Int =
		jdbc.update(
			"""
			UPDATE lmn_qc_risk_case
			SET latest_assess_record_id = ?, latest_assess_at = ?, latest_assess_submitted_at = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = 'ACTIVE'
				AND (
					latest_assess_at IS NULL
					OR latest_assess_at < ?
					OR (
						latest_assess_at = ?
						AND (latest_assess_submitted_at IS NULL OR latest_assess_submitted_at < ?)
					)
					OR (
						latest_assess_at = ? AND latest_assess_submitted_at = ?
						AND (latest_assess_record_id IS NULL OR latest_assess_record_id < ?)
					)
				)
			""".trimIndent(),
			recordId.trim(),
			Timestamp.from(assessedAt),
			Timestamp.from(submittedAt),
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
			Timestamp.from(assessedAt),
			Timestamp.from(assessedAt),
			Timestamp.from(submittedAt),
			Timestamp.from(assessedAt),
			Timestamp.from(submittedAt),
			recordId.trim(),
		)

	fun updateOwner(id: Long, ownerEmpNo: String?, ownerName: String?, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_qc_risk_case
			SET owner_emp_no = ?, owner_name = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			ownerEmpNo,
			ownerName,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	/** 转科：在监个案跟随就诊病区/科室（姓名床号读时联查，不落库）。 */
	fun updatePlace(
		id: Long,
		wardCode: String?,
		deptCode: String?,
		actor: AuditActor,
	): Int =
		jdbc.update(
			"""
			UPDATE lmn_qc_risk_case
			SET ward_code = ?, dept_code = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = 'ACTIVE'
			""".trimIndent(),
			wardCode,
			deptCode,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)

	private fun mapRow(rs: ResultSet): Row =
		Row(
			id = rs.getLong("id"),
			caseNo = rs.getString("case_no"),
			riskCode = rs.getString("risk_code"),
			riskName = rs.getString("risk_name"),
			riskLevel = rs.getString("risk_level"),
			status = rs.getString("status"),
			source = rs.getString("source"),
			cureNo = rs.getString("cure_no"),
			visitId = rs.getObject("visit_id")?.let { (it as Number).toLong() },
			wardCode = rs.getString("ward_code"),
			deptCode = rs.getString("dept_code"),
			patientName = rs.getString("patient_name"),
			bedNo = rs.getString("bed_no"),
			ownerEmpNo = rs.getString("owner_emp_no"),
			ownerName = rs.getString("owner_name"),
			enrolledAt = rs.getTimestamp("enrolled_at").toInstant(),
			latestAssessRecordId = rs.getString("latest_assess_record_id"),
			latestAssessAt = rs.getTimestamp("latest_assess_at")?.toInstant(),
			latestAssessSubmittedAt = rs.getTimestamp("latest_assess_submitted_at")?.toInstant(),
			clearedAt = rs.getTimestamp("cleared_at")?.toInstant(),
			clearReason = rs.getString("clear_reason"),
			clearNote = rs.getString("clear_note"),
			remark = rs.getString("remark"),
			reopenCount = rs.getInt("reopen_count"),
			lastReopenedAt = rs.getTimestamp("last_reopened_at")?.toInstant(),
			createTime = rs.getTimestamp("create_time").toInstant(),
			updateTime = rs.getTimestamp("update_time")?.toInstant(),
		)

	fun toLocalDate(instant: Instant?): LocalDate? =
		instant?.atZone(zone)?.toLocalDate()
}

@Repository
class QcRiskMeasureJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class Row(
		val id: Long,
		val caseId: Long,
		val content: String,
		val source: String,
		val tplCode: String?,
		val itemCode: String?,
		val freq: String?,
		val ownerEmpNo: String?,
		val ownerName: String?,
		val dueDate: LocalDate?,
		/** 结论码（[com.ljq.nursing.modules.qc.domain.QcWorkStatuses]）：-1 待完成 / 1 已完成 / 2 已取消。 */
		val status: Int,
		val doneNote: String?,
		/** 完成证据 JSON 数组；空=无需交证 */
		val evidenceForms: String?,
		val doneAt: Instant?,
		val doneBy: String?,
		val doneName: String?,
		val sortOrder: Int,
		val createTime: Instant,
		val updateTime: Instant?,
		val sourceRecordId: String? = null,
		val careItemId: String? = null,
	)

	companion object {
		private const val MEASURE_COLS =
			"m.id, m.case_id, m.content, m.source, m.tpl_code, m.item_code, m.care_item_id, m.freq, m.source_record_id, " +
				"m.owner_emp_no, m.owner_name, m.due_date, m.status, " +
				"m.done_note, m.evidence_forms, m.done_at, m.done_by, m.done_name, m.sort_order, m.create_time, m.update_time"
		private const val CARE_TPL_ACTIVE_EXPR = """
			CASE WHEN m.source = 'CARE_TPL' THEN EXISTS (
				SELECT 1 FROM lmn_care_item i
				WHERE i.id = m.care_item_id AND i.status = 1
			) ELSE 1 END
		"""
		private const val MEASURE_SELECT = "SELECT $MEASURE_COLS, $CARE_TPL_ACTIVE_EXPR AS care_tpl_active FROM lmn_qc_risk_measure m"
	}

	data class TodoRow(
		val measure: Row,
		val caseNo: String,
		val riskCode: String,
		val riskName: String?,
		val caseStatus: String,
		val wardCode: String?,
		val patientName: String?,
		val bedNo: String?,
		val cureNo: String,
	)

	fun findById(id: Long): Row? {
		val sql = "$MEASURE_SELECT WHERE m.id = ?"
		return jdbc.query(sql, { rs, _ -> mapRow(rs) }, id).firstOrNull()
	}

	/** 锁措施行，串行化任务完成回写与切批/删除取消。 */
	fun findByIdForUpdate(id: Long): Row? =
		jdbc.query(
			"$MEASURE_SELECT WHERE m.id = ? FOR UPDATE",
			{ rs, _ -> mapRow(rs) },
			id,
		).firstOrNull()

	fun listByCase(caseId: Long): List<Row> {
		val sql = """
			$MEASURE_SELECT
			WHERE m.case_id = ?
			ORDER BY m.sort_order ASC, m.id ASC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRow(rs) }, caseId)
	}

	fun listByCareItemIds(careItemIds: Collection<String>): List<Row> {
		val ids = careItemIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (ids.isEmpty()) return emptyList()
		val placeholders = ids.joinToString(",") { "?" }
		val sql = """
			$MEASURE_SELECT
			WHERE m.care_item_id IN ($placeholders)
			ORDER BY m.id ASC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRow(rs) }, *ids.toTypedArray())
	}

	fun listByCaseForUpdate(caseId: Long): List<Row> {
		val sql = """
			$MEASURE_SELECT
			WHERE m.case_id = ?
			ORDER BY m.sort_order ASC, m.id ASC
			FOR UPDATE
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRow(rs) }, caseId)
	}

	fun cancelPendingByIds(ids: Collection<Long>, note: String, actor: AuditActor): Int {
		if (ids.isEmpty()) return 0
		val placeholders = ids.joinToString(",") { "?" }
		val args = ArrayList<Any?>()
		args += note
		args += Timestamp.from(actor.at)
		args += actor.empNo
		args += actor.name
		args += Timestamp.from(actor.at)
		args += actor.empNo
		args += actor.name
		args.addAll(ids)
		return jdbc.update(
			"""
			UPDATE lmn_qc_risk_measure
			SET status = ${WorkStatus.CANCELLED}, done_note = ?, done_at = ?, done_by = ?, done_name = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id IN ($placeholders) AND status = ${WorkStatus.PENDING}
			""".trimIndent(),
			*args.toTypedArray(),
		)
	}

	fun findOpenByTplItem(caseId: Long, tplCode: String, itemCode: String): Row? {
		val sql = """
			$MEASURE_SELECT
			WHERE m.case_id = ? AND m.status = ${WorkStatus.PENDING}
				AND m.tpl_code = ? AND m.item_code = ?
				AND $CARE_TPL_ACTIVE_EXPR = 1
			ORDER BY m.id DESC LIMIT 1
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRow(rs) }, caseId, tplCode.trim(), itemCode.trim()).firstOrNull()
	}

	/** 只把仍有关联生效护理实例的模板措施计为待办；已停止实例保留历史但不阻塞转归。 */
	fun countOpenByCase(caseId: Long): Int =
		jdbc.queryForObject(
			"""
			SELECT COUNT(1) FROM lmn_qc_risk_measure m
			WHERE m.case_id = ? AND m.status = ${WorkStatus.PENDING}
				AND $CARE_TPL_ACTIVE_EXPR = 1
			""".trimIndent(),
			Int::class.java,
			caseId,
		) ?: 0

	fun insert(
		caseId: Long,
		content: String,
		ownerEmpNo: String?,
		ownerName: String?,
		dueDate: LocalDate?,
		sortOrder: Int,
		actor: AuditActor,
		source: String = "CUSTOM",
		tplCode: String? = null,
		itemCode: String? = null,
		freq: String? = null,
		evidenceForms: String? = null,
		sourceRecordId: String? = null,
		careItemId: String? = null,
	): Long {
		val key = GeneratedKeyHolder()
		jdbc.update({ con ->
			val ps = con.prepareStatement(
				"""
				INSERT INTO lmn_qc_risk_measure (
					case_id, content, source, tpl_code, item_code, care_item_id, freq, source_record_id,
					owner_emp_no, owner_name, due_date, status, evidence_forms, sort_order,
					create_time, create_by, create_name
				) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ${WorkStatus.PENDING}, ?, ?, ?, ?, ?)
				""".trimIndent(),
				Statement.RETURN_GENERATED_KEYS,
			)
			var i = 1
			ps.setLong(i++, caseId)
			ps.setString(i++, content)
			ps.setString(i++, source.trim().uppercase())
			ps.setString(i++, tplCode)
			ps.setString(i++, itemCode)
			ps.setString(i++, careItemId?.trim()?.ifBlank { null })
			ps.setString(i++, freq)
			ps.setString(i++, sourceRecordId?.trim()?.ifBlank { null })
			ps.setString(i++, ownerEmpNo)
			ps.setString(i++, ownerName)
			if (dueDate != null) ps.setDate(i++, Date.valueOf(dueDate)) else ps.setObject(i++, null)
			ps.setString(i++, evidenceForms)
			ps.setInt(i++, sortOrder)
			ps.setTimestamp(i++, Timestamp.from(actor.at))
			ps.setString(i++, actor.empNo)
			ps.setString(i, actor.name)
			ps
		}, key)
		return key.key?.toLong() ?: error("insert risk measure failed")
	}

	fun updateMeta(
		id: Long,
		content: String,
		ownerEmpNo: String?,
		ownerName: String?,
		dueDate: LocalDate?,
		sortOrder: Int,
		actor: AuditActor,
		evidenceForms: String? = null,
	) {
		jdbc.update(
			"""
			UPDATE lmn_qc_risk_measure
			SET content = ?, owner_emp_no = ?, owner_name = ?, due_date = ?, sort_order = ?,
				evidence_forms = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${WorkStatus.PENDING}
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
			UPDATE lmn_qc_risk_measure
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

	/** @return 影响行数 */
	fun markDone(id: Long, doneNote: String?, actor: AuditActor): Int {
		lockMeasure(id)
		return jdbc.update(
			"""
			UPDATE lmn_qc_risk_measure
			SET status = ${WorkStatus.DONE}, done_note = ?, done_at = ?, done_by = ?, done_name = ?,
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

	/** 转科：清空 OPEN 措施责任人（任务指派另清）。 */
	fun clearOwnerOpenByCase(caseId: Long, actor: AuditActor): Int =
		jdbc.update(
			"""
			UPDATE lmn_qc_risk_measure
			SET owner_emp_no = NULL, owner_name = NULL,
				update_time = ?, update_by = ?, update_name = ?
			WHERE case_id = ? AND status = ${WorkStatus.PENDING}
			""".trimIndent(),
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			caseId,
		)

	fun listOpenByOwner(ownerEmpNo: String): List<TodoRow> {
		val emp = ownerEmpNo.trim()
		if (emp.isEmpty()) return emptyList()
		val sql = """
			SELECT m.id, m.case_id, m.content, m.source, m.tpl_code, m.item_code, m.care_item_id, m.freq, m.source_record_id,
				m.owner_emp_no, m.owner_name, m.due_date, m.status,
				m.done_note, m.evidence_forms, m.done_at, m.done_by, m.done_name,
				m.sort_order, m.create_time, m.update_time,
				$CARE_TPL_ACTIVE_EXPR AS care_tpl_active,
				c.case_no, c.risk_code, c.risk_name, c.status AS case_status,
				c.ward_code, p.name AS patient_name, v.bed_no AS bed_no, c.cure_no
			FROM lmn_qc_risk_measure m
			INNER JOIN lmn_qc_risk_case c ON c.id = m.case_id
			LEFT JOIN lmn_visit v ON v.cure_no = c.cure_no
			LEFT JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE m.status = ${WorkStatus.PENDING}
				AND $CARE_TPL_ACTIVE_EXPR = 1
				AND m.owner_emp_no = ?
				AND c.status = 'ACTIVE'
			ORDER BY (m.due_date IS NULL), m.due_date ASC, m.id ASC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapTodo(rs) }, emp)
	}

	fun listOpenInScope(
		wardCodes: Collection<String>?,
		deptCodes: Collection<String>?,
		scopeAll: Boolean,
	): List<TodoRow> {
		val sql = StringBuilder(
			"""
			SELECT m.id, m.case_id, m.content, m.source, m.tpl_code, m.item_code, m.care_item_id, m.freq, m.source_record_id,
				m.owner_emp_no, m.owner_name, m.due_date, m.status,
				m.done_note, m.evidence_forms, m.done_at, m.done_by, m.done_name,
				m.sort_order, m.create_time, m.update_time,
				$CARE_TPL_ACTIVE_EXPR AS care_tpl_active,
				c.case_no, c.risk_code, c.risk_name, c.status AS case_status,
				c.ward_code, p.name AS patient_name, v.bed_no AS bed_no, c.cure_no
			FROM lmn_qc_risk_measure m
			INNER JOIN lmn_qc_risk_case c ON c.id = m.case_id
			LEFT JOIN lmn_visit v ON v.cure_no = c.cure_no
			LEFT JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE m.status = ${WorkStatus.PENDING} AND c.status = 'ACTIVE'
				AND $CARE_TPL_ACTIVE_EXPR = 1
			""".trimIndent(),
		)
		val args = ArrayList<Any?>()
		if (!scopeAll) {
			val wards = wardCodes.orEmpty().filter { it.isNotBlank() }
			val depts = deptCodes.orEmpty().filter { it.isNotBlank() }
			if (wards.isEmpty() && depts.isEmpty()) return emptyList()
			val parts = ArrayList<String>()
			if (wards.isNotEmpty()) {
				parts += "UPPER(c.ward_code) IN (${wards.joinToString(",") { "?" }})"
				args.addAll(wards.map { it.uppercase() })
			}
			if (depts.isNotEmpty()) {
				parts += "UPPER(c.dept_code) IN (${depts.joinToString(",") { "?" }})"
				args.addAll(depts.map { it.uppercase() })
			}
			sql.append(" AND (").append(parts.joinToString(" OR ")).append(")")
		}
		sql.append(" ORDER BY (m.due_date IS NULL), m.due_date ASC, m.id ASC")
		return jdbc.query(sql.toString(), { rs, _ -> mapTodo(rs) }, *args.toTypedArray())
	}

	private fun mapTodo(rs: ResultSet): TodoRow =
		TodoRow(
			measure = mapRow(rs),
			caseNo = rs.getString("case_no"),
			riskCode = rs.getString("risk_code"),
			riskName = rs.getString("risk_name"),
			caseStatus = rs.getString("case_status"),
			wardCode = rs.getString("ward_code"),
			patientName = rs.getString("patient_name"),
			bedNo = rs.getString("bed_no"),
			cureNo = rs.getString("cure_no"),
		)

	private fun lockMeasure(id: Long) {
		jdbc.query(
			"SELECT id FROM lmn_qc_risk_measure WHERE id = ? FOR UPDATE",
			{ rs, _ -> rs.getLong("id") },
			id,
		)
	}

	private fun mapRow(rs: ResultSet): Row {
		val source = rs.getString("source") ?: "CUSTOM"
		val rawStatus = rs.getInt("status")
		val projectedCancelled = source == "CARE_TPL" &&
			rawStatus == WorkStatus.PENDING && rs.getInt("care_tpl_active") == 0
		return Row(
			id = rs.getLong("id"),
			caseId = rs.getLong("case_id"),
			content = rs.getString("content"),
			source = source,
			tplCode = rs.getString("tpl_code"),
			itemCode = rs.getString("item_code"),
			freq = rs.getString("freq"),
			ownerEmpNo = rs.getString("owner_emp_no"),
			ownerName = rs.getString("owner_name"),
			dueDate = rs.getDate("due_date")?.toLocalDate(),
			status = if (projectedCancelled) WorkStatus.CANCELLED else rawStatus,
			doneNote = if (projectedCancelled) "护理措施已停止" else rs.getString("done_note"),
			evidenceForms = rs.getString("evidence_forms"),
			doneAt = rs.getTimestamp("done_at")?.toInstant(),
			doneBy = rs.getString("done_by"),
			doneName = rs.getString("done_name"),
			sortOrder = rs.getInt("sort_order"),
			createTime = rs.getTimestamp("create_time").toInstant(),
			updateTime = rs.getTimestamp("update_time")?.toInstant(),
			sourceRecordId = rs.getString("source_record_id"),
			careItemId = rs.getString("care_item_id"),
		)
	}
}
