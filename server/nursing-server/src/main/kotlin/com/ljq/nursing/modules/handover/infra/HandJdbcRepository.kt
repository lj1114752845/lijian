package com.ljq.nursing.modules.handover.infra

import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Date
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.LocalDate
import java.time.LocalDateTime

@Repository
class HandJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class ShiftRow(
		val id: Long,
		val wardCode: String,
		val wardName: String?,
		val shiftDate: LocalDate,
		val shiftType: String,
		val status: String,
		val fromEmpNo: String?,
		val fromName: String?,
		val toEmpNo: String?,
		val toName: String?,
		val submitTime: LocalDateTime?,
		val acceptTime: LocalDateTime?,
		val summary: String?,
		val inCount: Int,
		val outCount: Int,
		val criticalCount: Int,
		/** 扩展 JSON：班次窗口快照 + 系统关注项快照等 */
		val extProperties: String? = null,
		val updateTime: LocalDateTime? = null,
		val updateName: String? = null,
	)

	data class PatientRow(
		val id: Long,
		val shiftId: Long,
		val visitId: Long?,
		val cureNo: String?,
		val bedNo: String?,
		val patientName: String?,
		val sex: String?,
		val ageText: String?,
		val nurseLevel: String?,
		val dangerLevel: String?,
		val diagnosis: String?,
		val category: String,
		val modelCode: String?,
		val sortOrder: Int,
		val included: Int,
		val focusNote: String?,
		val situation: String?,
		val background: String?,
		val assessment: String?,
		val recommendation: String?,
		val todoText: String?,
		val riskTags: String?,
		val updateTime: LocalDateTime? = null,
		val updateName: String? = null,
	)

	data class PatientInsert(
		val visit: VisitSnap,
		val category: String,
		val sortOrder: Int,
		val modelCode: String?,
		val focusNote: String,
		val situation: String?,
		val background: String?,
		val assessment: String?,
		val recommendation: String?,
		val todoText: String?,
	)

	data class PatientNotesUpdate(
		val id: Long,
		val included: Int,
		val focusNote: String?,
		val situation: String?,
		val background: String?,
		val assessment: String?,
		val recommendation: String?,
		val todoText: String?,
	)

	data class VisitSnap(
		val visitId: Long,
		val patientId: String?,
		val hisVisitId: String?,
		val cureNo: String?,
		val bedNo: String?,
		val name: String?,
		val sex: String?,
		val ageText: String?,
		val nurseLevel: String?,
		val dangerLevel: String?,
		val diagnosis: String?,
		val riskTags: String?,
		val status: String,
	)

	fun findShifts(wardCode: String, shiftDate: LocalDate): List<ShiftRow> {
		val sql = """
			SELECT id, ward_code, ward_name, shift_date, shift_type, status,
				from_emp_no, from_name, to_emp_no, to_name,
				submit_time, accept_time, summary, in_count, out_count, critical_count,
				ext_properties, update_time, update_name
			FROM lmn_hand_shift
			WHERE ward_code = ? AND shift_date = ? AND status <> 'CANCELLED'
			ORDER BY shift_type, id
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapShift(rs) }, wardCode, Date.valueOf(shiftDate))
	}

	fun findShift(id: Long): ShiftRow? {
		val sql = """
			SELECT id, ward_code, ward_name, shift_date, shift_type, status,
				from_emp_no, from_name, to_emp_no, to_name,
				submit_time, accept_time, summary, in_count, out_count, critical_count,
				ext_properties, update_time, update_name
			FROM lmn_hand_shift WHERE id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapShift(rs) }, id).firstOrNull()
	}

	fun findActiveShift(wardCode: String, shiftDate: LocalDate, shiftType: String): ShiftRow? {
		val sql = """
			SELECT id, ward_code, ward_name, shift_date, shift_type, status,
				from_emp_no, from_name, to_emp_no, to_name,
				submit_time, accept_time, summary, in_count, out_count, critical_count,
				ext_properties, update_time, update_name
			FROM lmn_hand_shift
			WHERE ward_code = ? AND shift_date = ? AND shift_type = ?
				AND status IN ('DRAFT', 'SUBMITTED', 'ACCEPTED')
			ORDER BY id DESC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapShift(rs) }, wardCode, Date.valueOf(shiftDate), shiftType)
			.firstOrNull()
	}

	fun findPatients(shiftId: Long): List<PatientRow> {
		val sql = """
			SELECT id, shift_id, visit_id, cure_no, bed_no, patient_name, sex, age_text,
				nurse_level, danger_level, diagnosis, category, model_code, sort_order, included,
				focus_note, situation, background, assessment, recommendation, todo_text, risk_tags,
				update_time, update_name
			FROM lmn_hand_patient
			WHERE shift_id = ?
			ORDER BY sort_order, id
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapPatient(rs) }, shiftId)
	}

	fun findPatient(id: Long): PatientRow? {
		val sql = """
			SELECT id, shift_id, visit_id, cure_no, bed_no, patient_name, sex, age_text,
				nurse_level, danger_level, diagnosis, category, model_code, sort_order, included,
				focus_note, situation, background, assessment, recommendation, todo_text, risk_tags,
				update_time, update_name
			FROM lmn_hand_patient WHERE id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapPatient(rs) }, id).firstOrNull()
	}

	/** 本病区就诊快照；诊断只读 main_diag。在床状态 SQL 下推，调用方 VisitStatuses 兜底。 */
	fun findVisitsForWard(wardCodes: List<String>): List<VisitSnap> {
		if (wardCodes.isEmpty()) return emptyList()
		val placeholders = wardCodes.joinToString(",") { "?" }
		val sql = """
			SELECT v.id, v.patient_id, v.his_visit_id, v.cure_no, v.bed_no,
				p.name, p.sex, p.age_text, v.nurse_level, v.danger_level,
				v.main_diag AS diagnosis,
				v.risk_tags, v.status
			FROM lmn_visit v
			INNER JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE v.ward_code IN ($placeholders)
				AND v.status IN (${VisitStatuses.onBedStatusCodes().joinToString(",") { "'$it'" }})
			ORDER BY v.bed_no, v.id
		""".trimIndent()
		return jdbc.query(sql, { rs, _ ->
			VisitSnap(
				visitId = rs.getLong(1),
				patientId = rs.getString(2),
				hisVisitId = rs.getString(3),
				cureNo = rs.getString(4),
				bedNo = rs.getString(5),
				name = rs.getString(6),
				sex = rs.getString(7),
				ageText = rs.getString(8),
				nurseLevel = rs.getString(9),
				dangerLevel = rs.getString(10),
				diagnosis = rs.getString(11),
				riskTags = rs.getString(12),
				status = rs.getString(13)?.trim().orEmpty(),
			)
		}, *wardCodes.toTypedArray())
	}

	fun insertShift(
		wardCode: String,
		wardName: String,
		shiftDate: LocalDate,
		shiftType: String,
		fromEmpNo: String,
		fromName: String,
		summary: String,
		inCount: Int,
		outCount: Int,
		criticalCount: Int,
		now: LocalDateTime,
		operatorEmp: String,
		operatorName: String,
	): Long {
		val activeKey = activeKeyOf(wardCode, shiftDate, shiftType)
		val sql = """
			INSERT INTO lmn_hand_shift (
				ward_code, ward_name, shift_date, shift_type, status, active_key,
				from_emp_no, from_name, summary,
				in_count, out_count, transfer_in, transfer_out, admit_count, critical_count,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, 'DRAFT', ?, ?, ?, ?, ?, ?, 0, 0, 0, ?, ?, ?, ?)
		""".trimIndent()
		return jdbc.insertWithIdentity(sql) { ps ->
			var i = 1
			ps.setString(i++, wardCode)
			ps.setString(i++, wardName)
			ps.setDate(i++, Date.valueOf(shiftDate))
			ps.setString(i++, shiftType)
			ps.setString(i++, activeKey)
			ps.setString(i++, fromEmpNo)
			ps.setString(i++, fromName)
			ps.setString(i++, summary)
			ps.setInt(i++, inCount)
			ps.setInt(i++, outCount)
			ps.setInt(i++, criticalCount)
			ps.setTimestamp(i++, Timestamp.valueOf(now))
			ps.setString(i++, operatorEmp)
			ps.setString(i, operatorName)
		}
	}

	companion object {
		/** 有效交班单唯一键；作废后置空，允许同日同班再建。 */
		fun activeKeyOf(wardCode: String, shiftDate: LocalDate, shiftType: String): String =
			"${wardCode.trim().uppercase()}|${shiftDate}|${shiftType.trim().uppercase()}"
	}

	fun insertPatients(
		shiftId: Long,
		rows: Collection<PatientInsert>,
		now: LocalDateTime,
		operatorEmp: String,
		operatorName: String,
	) {
		if (rows.isEmpty()) return
		val sql = """
			INSERT INTO lmn_hand_patient (
				shift_id, visit_id, patient_id, his_visit_id, cure_no, bed_no,
				patient_name, sex, age_text, nurse_level, danger_level, diagnosis,
				category, sort_order, included, model_code, focus_note,
				situation, background, assessment, recommendation, todo_text, risk_tags,
				create_time, create_by, create_name
			) VALUES (
				?, ?, ?, ?, ?, ?,
				?, ?, ?, ?, ?, ?,
				?, ?, 1, ?, ?,
				?, ?, ?, ?, ?, ?,
				?, ?, ?
			)
		""".trimIndent()
		val timestamp = Timestamp.valueOf(now)
		val args = rows.map { row ->
			val v = row.visit
			arrayOf<Any?>(
				shiftId, v.visitId, v.patientId, v.hisVisitId, v.cureNo, v.bedNo,
				v.name, v.sex, v.ageText, v.nurseLevel, v.dangerLevel, v.diagnosis,
				row.category, row.sortOrder, row.modelCode, row.focusNote,
				row.situation, row.background, row.assessment, row.recommendation, row.todoText, v.riskTags,
				timestamp, operatorEmp, operatorName,
			)
		}
		jdbc.batchUpdate(sql, args)
	}

	fun updateShiftSummary(id: Long, summary: String, empNo: String, name: String, now: LocalDateTime): Int {
		return jdbc.update(
			"""
			UPDATE lmn_hand_shift SET summary = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status IN ('DRAFT', 'SUBMITTED', 'ACCEPTED')
			""".trimIndent(),
			summary, Timestamp.valueOf(now), empNo, name, id,
		)
	}

	/**
	 * 只写扩展 JSON。
	 * 不更新 update_time：建单写窗口快照、刷新关注项都不算「人工保存」，
	 * 否则 update_time 非空会让首次保存判定失败、关注项快照永远不生成。
	 */
	fun updateExtProperties(id: Long, extJson: String?) {
		jdbc.update(
			"UPDATE lmn_hand_shift SET ext_properties = ? WHERE id = ?",
			extJson, id,
		)
	}

	private val patientNotesUpdateSql = """
		UPDATE lmn_hand_patient SET
			included = ?,
			focus_note = ?,
			situation = ?,
			background = ?,
			assessment = ?,
			recommendation = ?,
			todo_text = ?,
			update_time = ?, update_by = ?, update_name = ?
		WHERE id = ?
			AND EXISTS (
				SELECT 1 FROM lmn_hand_shift s
				WHERE s.id = lmn_hand_patient.shift_id
					AND s.status IN ('DRAFT', 'SUBMITTED', 'ACCEPTED')
			)
	""".trimIndent()

	fun updatePatientNotes(
		id: Long,
		included: Int?,
		focusNote: String?,
		situation: String?,
		background: String?,
		assessment: String?,
		recommendation: String?,
		todoText: String?,
		empNo: String,
		name: String,
		now: LocalDateTime,
	): Int {
		return jdbc.update(
			patientNotesUpdateSql,
			included ?: 1,
			focusNote,
			situation,
			background,
			assessment,
			recommendation,
			todoText,
			Timestamp.valueOf(now),
			empNo,
			name,
			id,
		)
	}

	/** 整单保存批量更新；返回计数供 Service 发现并发状态变化，并由外层事务整体回滚。 */
	fun updatePatientNotesBatch(
		rows: Collection<PatientNotesUpdate>,
		empNo: String,
		name: String,
		now: LocalDateTime,
	): IntArray {
		if (rows.isEmpty()) return IntArray(0)
		val timestamp = Timestamp.valueOf(now)
		val args = rows.map { row ->
			arrayOf<Any?>(
				row.included, row.focusNote, row.situation, row.background, row.assessment,
				row.recommendation, row.todoText, timestamp, empNo, name, row.id,
			)
		}
		return jdbc.batchUpdate(patientNotesUpdateSql, args)
	}

	fun markSubmitted(id: Long, empNo: String, name: String, now: LocalDateTime): Int {
		return jdbc.update(
			"""
			UPDATE lmn_hand_shift SET status = 'SUBMITTED', from_emp_no = ?, from_name = ?,
				submit_time = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = 'DRAFT'
			""".trimIndent(),
			empNo, name, Timestamp.valueOf(now), Timestamp.valueOf(now), empNo, name, id,
		)
	}

	fun markAccepted(id: Long, empNo: String, name: String, now: LocalDateTime): Int {
		return jdbc.update(
			"""
			UPDATE lmn_hand_shift SET status = 'ACCEPTED', to_emp_no = ?, to_name = ?,
				accept_time = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = 'SUBMITTED'
			""".trimIndent(),
			empNo, name, Timestamp.valueOf(now), Timestamp.valueOf(now), empNo, name, id,
		)
	}

	fun markCancelled(id: Long, empNo: String, name: String, now: LocalDateTime): Int {
		return jdbc.update(
			"""
			UPDATE lmn_hand_shift SET status = 'CANCELLED', active_key = NULL,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status IN ('DRAFT', 'SUBMITTED')
			""".trimIndent(),
			Timestamp.valueOf(now), empNo, name, id,
		)
	}

	private fun mapShift(rs: ResultSet): ShiftRow {
		return ShiftRow(
			id = rs.getLong("id"),
			wardCode = rs.getString("ward_code") ?: "",
			wardName = rs.getString("ward_name"),
			shiftDate = rs.getDate("shift_date").toLocalDate(),
			shiftType = rs.getString("shift_type") ?: "DAY",
			status = rs.getString("status") ?: "DRAFT",
			fromEmpNo = rs.getString("from_emp_no"),
			fromName = rs.getString("from_name"),
			toEmpNo = rs.getString("to_emp_no"),
			toName = rs.getString("to_name"),
			submitTime = rs.getTimestamp("submit_time")?.toLocalDateTime(),
			acceptTime = rs.getTimestamp("accept_time")?.toLocalDateTime(),
			summary = rs.getString("summary"),
			inCount = rs.getInt("in_count"),
			outCount = rs.getInt("out_count"),
			criticalCount = rs.getInt("critical_count"),
			extProperties = rs.getString("ext_properties"),
			updateTime = rs.getTimestamp("update_time")?.toLocalDateTime(),
			updateName = rs.getString("update_name"),
		)
	}

	private fun mapPatient(rs: ResultSet): PatientRow {
		return PatientRow(
			id = rs.getLong("id"),
			shiftId = rs.getLong("shift_id"),
			visitId = rs.getObject("visit_id") as Long?,
			cureNo = rs.getString("cure_no"),
			bedNo = rs.getString("bed_no"),
			patientName = rs.getString("patient_name"),
			sex = rs.getString("sex"),
			ageText = rs.getString("age_text"),
			nurseLevel = rs.getString("nurse_level"),
			dangerLevel = rs.getString("danger_level"),
			diagnosis = rs.getString("diagnosis"),
			category = rs.getString("category") ?: "IN_WARD",
			modelCode = rs.getString("model_code"),
			sortOrder = rs.getInt("sort_order"),
			included = rs.getInt("included"),
			focusNote = rs.getString("focus_note"),
			situation = rs.getString("situation"),
			background = rs.getString("background"),
			assessment = rs.getString("assessment"),
			recommendation = rs.getString("recommendation"),
			todoText = rs.getString("todo_text"),
			riskTags = rs.getString("risk_tags"),
			updateTime = rs.getTimestamp("update_time")?.toLocalDateTime(),
			updateName = rs.getString("update_name"),
		)
	}
}
