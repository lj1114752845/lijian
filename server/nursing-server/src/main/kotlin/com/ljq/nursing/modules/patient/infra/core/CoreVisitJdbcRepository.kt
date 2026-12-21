package com.ljq.nursing.modules.patient.infra.core

import com.ljq.nursing.common.audit.AuditActor
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.support.GeneratedKeyHolder
import org.springframework.stereotype.Repository
import java.sql.PreparedStatement
import java.sql.Statement
import java.sql.Timestamp
import java.sql.Types
import java.time.Instant

/** 就诊主数据唯一 SQL 入口。 */
@Repository
class CoreVisitJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class VisitSnapshot(
		val patientId: String,
		val visitId: Long,
		val wardCode: String?,
	)

	data class RuleContextSnapshot(
		val patientId: String,
		val visitId: String?,
		val wardCode: String?,
		val patient: Map<String, Any?>,
		val visit: Map<String, Any?>,
	)

	data class VisitLocateRow(
		val patientId: String,
		val visitId: String?,
		val wardCode: String?,
		val wardName: String?,
		val deptCode: String?,
		val deptName: String?,
		val bedNo: String?,
		val visitSqNo: String?,
		val visitTypeCode: String?,
		val visitTypeName: String?,
	)

	data class RealtimeVisitHint(
		val wardCode: String?,
		val bedNo: String?,
		val patientName: String?,
	)

	data class PatientScanValues(
		val cureNo: String,
		val bedNo: String?,
		val patientId: String,
		val patientName: String?,
		val medicalRecordNo: String?,
	)

	fun findVisitIdByCureNo(cureNo: String): Long? {
		return jdbc.query(
			"SELECT id FROM lmn_visit WHERE cure_no = ? LIMIT 1",
			{ rs, _ -> rs.getLong("id") },
			cureNo.trim(),
		).firstOrNull()
	}

	fun findWardCodeByCureNo(cureNo: String): String? {
		return jdbc.query(
			"SELECT ward_code FROM lmn_visit WHERE cure_no = ? LIMIT 1",
			{ rs, _ -> rs.getString("ward_code") },
			cureNo.trim(),
		).firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
	}

	/** 已存在就诊的患者号；无行返回 null。 */
	fun findPatientIdByCureNo(cureNo: String): String? {
		return jdbc.query(
			"SELECT patient_id FROM lmn_visit WHERE cure_no = ? LIMIT 1",
			{ rs, _ -> rs.getString("patient_id") },
			cureNo.trim(),
		).firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
	}

	fun findPatientIdByVisitId(visitId: Long): String? {
		return jdbc.query(
			"SELECT patient_id FROM lmn_visit WHERE id = ? LIMIT 1",
			{ rs, _ -> rs.getString("patient_id") },
			visitId,
		).firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
	}

	fun findSnapshotByCureNo(cureNo: String): VisitSnapshot? {
		val key = cureNo.trim()
		if (key.isEmpty()) return null
		return jdbc.query(
			"SELECT patient_id, id, ward_code FROM lmn_visit WHERE cure_no = ? LIMIT 1",
			{ rs, _ ->
				VisitSnapshot(
					patientId = rs.getString("patient_id"),
					visitId = rs.getLong("id"),
					wardCode = rs.getString("ward_code"),
				)
			},
			key,
		).firstOrNull()
	}

	fun findRuleContextByCureNo(cureNo: String): RuleContextSnapshot? {
		val key = cureNo.trim()
		if (key.isEmpty()) return null
		return jdbc.query(
			"""
			SELECT
				v.id AS visit_pk,
				v.patient_id,
				v.his_visit_id,
				v.cure_no,
				v.visit_sq_no,
				v.visit_type_code,
				v.visit_type_name,
				v.status AS visit_status,
				v.dept_code,
				v.dept_name,
				v.ward_code,
				v.ward_name,
				v.bed_no,
				v.room_no,
				v.main_diag,
				v.main_diag_code,
				v.in_diag,
				v.nurse_level,
				v.danger_level,
				v.duty_doctor_emp_no,
				v.duty_doctor_name,
				v.duty_nurse_emp_no,
				v.duty_nurse_name,
				v.risk_tags,
				v.diet_code,
				v.diet_name,
				p.name AS patient_name,
				p.sex,
				p.age_text,
				p.medical_record_no,
				p.sensitivity
			FROM lmn_visit v
			LEFT JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE v.cure_no = ?
			LIMIT 1
			""".trimIndent(),
			{ rs, _ ->
				val patientId = rs.getString("patient_id").orEmpty()
				val visitPk = rs.getObject("visit_pk")?.toString()
				val ward = rs.getString("ward_code")?.trim()?.ifBlank { null }
				val patient = linkedMapOf<String, Any?>(
					"patientId" to patientId,
					"name" to rs.getString("patient_name"),
					"sex" to rs.getString("sex"),
					"ageText" to rs.getString("age_text"),
					"medicalRecordNo" to rs.getString("medical_record_no"),
					"sensitivity" to rs.getString("sensitivity"),
				)
				val visit = linkedMapOf<String, Any?>(
					"visitId" to visitPk,
					"hisVisitId" to rs.getString("his_visit_id"),
					"cureNo" to rs.getString("cure_no"),
					"visitSqNo" to rs.getString("visit_sq_no"),
					"visitTypeCode" to rs.getString("visit_type_code"),
					"visitTypeName" to rs.getString("visit_type_name"),
					"status" to rs.getString("visit_status"),
					"deptCode" to rs.getString("dept_code"),
					"deptName" to rs.getString("dept_name"),
					"wardCode" to ward,
					"wardName" to rs.getString("ward_name"),
					"bedNo" to rs.getString("bed_no"),
					"roomNo" to rs.getString("room_no"),
					"mainDiag" to rs.getString("main_diag"),
					"mainDiagCode" to rs.getString("main_diag_code"),
					"inDiag" to rs.getString("in_diag"),
					"nurseLevel" to rs.getString("nurse_level"),
					"dangerLevel" to rs.getString("danger_level"),
					"dutyDoctorEmpNo" to rs.getString("duty_doctor_emp_no"),
					"dutyDoctorName" to rs.getString("duty_doctor_name"),
					"dutyNurseEmpNo" to rs.getString("duty_nurse_emp_no"),
					"dutyNurseName" to rs.getString("duty_nurse_name"),
					"riskTags" to rs.getString("risk_tags"),
					"dietCode" to rs.getString("diet_code"),
					"dietName" to rs.getString("diet_name"),
				)
				RuleContextSnapshot(patientId, visitPk, ward, patient, visit)
			},
			key,
		).firstOrNull()
	}

	fun findVisitLocateByCureNo(cureNo: String): VisitLocateRow? {
		val key = cureNo.trim()
		if (key.isEmpty()) return null
		return jdbc.query(
			"""
			SELECT patient_id, id, ward_code, ward_name, dept_code, dept_name, bed_no,
				visit_sq_no, visit_type_code, visit_type_name
			FROM lmn_visit WHERE cure_no = ? LIMIT 1
			""".trimIndent(),
			{ rs, _ ->
				VisitLocateRow(
					patientId = rs.getString("patient_id"),
					visitId = rs.getObject("id")?.toString(),
					wardCode = rs.getString("ward_code"),
					wardName = rs.getString("ward_name"),
					deptCode = rs.getString("dept_code"),
					deptName = rs.getString("dept_name"),
					bedNo = rs.getString("bed_no"),
					visitSqNo = rs.getString("visit_sq_no"),
					visitTypeCode = rs.getString("visit_type_code"),
					visitTypeName = rs.getString("visit_type_name"),
				)
			},
			key,
		).firstOrNull()
	}

	fun findRealtimeVisitHint(cureNo: String): RealtimeVisitHint? {
		val key = cureNo.trim()
		if (key.isEmpty()) return null
		return jdbc.query(
			"""
			SELECT v.ward_code, v.bed_no, p.name AS patient_name
			FROM lmn_visit v
			LEFT JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE v.cure_no = ?
			ORDER BY CASE WHEN UPPER(TRIM(v.status)) IN ('IN','WARD_IN','TRANSFER') THEN 0 ELSE 1 END, v.id DESC
			LIMIT 1
			""".trimIndent(),
			{ rs, _ ->
				RealtimeVisitHint(
					wardCode = rs.getString("ward_code")?.trim()?.takeIf { it.isNotEmpty() },
					bedNo = rs.getString("bed_no")?.trim()?.takeIf { it.isNotEmpty() },
					patientName = rs.getString("patient_name")?.trim()?.takeIf { it.isNotEmpty() },
				)
			},
			key,
		).firstOrNull()
	}

	fun findPatientScanValues(cureNo: String): PatientScanValues? {
		val key = cureNo.trim()
		if (key.isEmpty()) return null
		return jdbc.query(
			"""
			SELECT v.cure_no, v.bed_no, v.patient_id, p.name AS patient_name, p.medical_record_no
			FROM lmn_visit v
			LEFT JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE v.cure_no = ?
			LIMIT 1
			""".trimIndent(),
			{ rs, _ ->
				PatientScanValues(
					cureNo = rs.getString("cure_no"),
					bedNo = rs.getString("bed_no"),
					patientId = rs.getString("patient_id"),
					patientName = rs.getString("patient_name"),
					medicalRecordNo = rs.getString("medical_record_no"),
				)
			},
			key,
		).firstOrNull()
	}

	fun insertVisit(
		patientId: String,
		hisVisitId: String?,
		cureNo: String,
		status: String,
		deptCode: String?,
		deptName: String?,
		wardCode: String?,
		wardName: String?,
		bedNo: String?,
		roomNo: String?,
		inTime: Instant?,
		outTime: Instant?,
		wardInTime: Instant?,
		inDiag: String?,
		inDiagCode: String?,
		mainDiag: String?,
		mainDiagCode: String?,
		admitSource: String?,
		insuranceType: String?,
		nurseLevel: String?,
		dangerLevel: String?,
		dietCode: String?,
		dietName: String?,
		visitTimes: Int?,
		actor: AuditActor,
		visitSqNo: String? = null,
		visitTypeCode: String? = null,
		visitTypeName: String? = null,
	): Long {
		val key = GeneratedKeyHolder()
		val now = Timestamp.from(actor.at)
		jdbc.update({ con ->
			val ps = con.prepareStatement(
				"""
				INSERT INTO lmn_visit (
					patient_id, his_visit_id, cure_no, visit_sq_no, visit_type_code, visit_type_name, status,
					dept_code, dept_name, ward_code, ward_name, bed_no, room_no,
					in_time, out_time, ward_in_time,
					in_diag, in_diag_code, main_diag, main_diag_code,
					admit_source, insurance_type, nurse_level, danger_level,
					diet_code, diet_name, visit_times, his_sync_time,
					create_time, create_by, create_name
				) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
				""".trimIndent(),
				Statement.RETURN_GENERATED_KEYS,
			)
			bindVisit(
				ps, patientId, hisVisitId, cureNo, visitSqNo, visitTypeCode, visitTypeName, status,
				deptCode, deptName, wardCode, wardName, bedNo, roomNo, inTime, outTime, wardInTime,
				inDiag, inDiagCode, mainDiag, mainDiagCode, admitSource, insuranceType, nurseLevel,
				dangerLevel, dietCode, dietName, visitTimes, now, actor, insert = true,
			)
			ps
		}, key)
		return key.key?.toLong() ?: findVisitIdByCureNo(cureNo)
			?: throw IllegalStateException("insert visit 未返回 id")
	}

	fun updateVisit(
		visitId: Long,
		patientId: String,
		hisVisitId: String?,
		status: String?,
		deptCode: String?,
		deptName: String?,
		wardCode: String?,
		wardName: String?,
		bedNo: String?,
		roomNo: String?,
		inTime: Instant?,
		outTime: Instant?,
		wardInTime: Instant?,
		inDiag: String?,
		inDiagCode: String?,
		mainDiag: String?,
		mainDiagCode: String?,
		admitSource: String?,
		insuranceType: String?,
		nurseLevel: String?,
		dangerLevel: String?,
		dietCode: String?,
		dietName: String?,
		visitTimes: Int?,
		actor: AuditActor,
		visitSqNo: String? = null,
		visitTypeCode: String? = null,
		visitTypeName: String? = null,
	) {
		val now = Timestamp.from(actor.at)
		jdbc.update(
			"""
			UPDATE lmn_visit SET
				patient_id = ?,
				his_visit_id = COALESCE(?, his_visit_id),
				visit_sq_no = COALESCE(?, visit_sq_no),
				visit_type_code = COALESCE(?, visit_type_code),
				visit_type_name = COALESCE(?, visit_type_name),
				status = COALESCE(?, status),
				dept_code = COALESCE(?, dept_code),
				dept_name = COALESCE(?, dept_name),
				ward_code = COALESCE(?, ward_code),
				ward_name = COALESCE(?, ward_name),
				bed_no = COALESCE(?, bed_no),
				room_no = COALESCE(?, room_no),
				in_time = COALESCE(?, in_time),
				out_time = COALESCE(?, out_time),
				ward_in_time = COALESCE(?, ward_in_time),
				in_diag = COALESCE(?, in_diag),
				in_diag_code = COALESCE(?, in_diag_code),
				main_diag = COALESCE(?, main_diag),
				main_diag_code = COALESCE(?, main_diag_code),
				admit_source = COALESCE(?, admit_source),
				insurance_type = COALESCE(?, insurance_type),
				nurse_level = COALESCE(?, nurse_level),
				danger_level = COALESCE(?, danger_level),
				diet_code = COALESCE(?, diet_code),
				diet_name = COALESCE(?, diet_name),
				visit_times = COALESCE(?, visit_times),
				his_sync_time = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			patientId, hisVisitId, visitSqNo, visitTypeCode, visitTypeName, status,
			deptCode, deptName, wardCode, wardName, bedNo, roomNo,
			inTime?.let { Timestamp.from(it) }, outTime?.let { Timestamp.from(it) }, wardInTime?.let { Timestamp.from(it) },
			inDiag, inDiagCode, mainDiag, mainDiagCode, admitSource, insuranceType, nurseLevel, dangerLevel,
			dietCode, dietName, visitTimes, now, now, actor.empNo, actor.name, visitId,
		)
	}

	fun updateDutyStaff(
		visitId: Long,
		doctorEmpNo: String?,
		doctorName: String?,
		nurseEmpNo: String?,
		nurseName: String?,
		setDoctor: Boolean,
		setNurse: Boolean,
		actor: AuditActor,
	) {
		if (!setDoctor && !setNurse) return
		val now = Timestamp.from(actor.at)
		jdbc.update(
			"""
			UPDATE lmn_visit SET
				duty_doctor_emp_no = IF(? = 1, ?, duty_doctor_emp_no),
				duty_doctor_name = IF(? = 1, ?, duty_doctor_name),
				duty_nurse_emp_no = IF(? = 1, ?, duty_nurse_emp_no),
				duty_nurse_name = IF(? = 1, ?, duty_nurse_name),
				his_sync_time = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			if (setDoctor) 1 else 0, doctorEmpNo,
			if (setDoctor) 1 else 0, doctorName,
			if (setNurse) 1 else 0, nurseEmpNo,
			if (setNurse) 1 else 0, nurseName,
			now, now, actor.empNo, actor.name, visitId,
		)
	}

	fun updateNurseLevel(cureNo: String, nurseLevel: String, actor: AuditActor): Int {
		return jdbc.update(
			"""
			UPDATE lmn_visit SET nurse_level = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE cure_no = ?
			""".trimIndent(),
			nurseLevel,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			cureNo.trim(),
		)
	}

	/** 饮食医嘱 → 就诊属性（不进执行任务）。 */
	fun updateDiet(cureNo: String, dietCode: String?, dietName: String?, actor: AuditActor): Int {
		return jdbc.update(
			"""
			UPDATE lmn_visit SET
				diet_code = COALESCE(?, diet_code),
				diet_name = COALESCE(?, diet_name),
				update_time = ?, update_by = ?, update_name = ?
			WHERE cure_no = ?
			""".trimIndent(),
			dietCode?.trim()?.takeIf { it.isNotEmpty() },
			dietName?.trim()?.takeIf { it.isNotEmpty() },
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			cureNo.trim(),
		)
	}

	fun updateDiagnosis(visitId: Long, name: String, code: String?, actor: AuditActor): Int {
		return jdbc.update(
			"""
			UPDATE lmn_visit SET
				main_diag = ?,
				main_diag_code = COALESCE(?, main_diag_code),
				in_diag = ?,
				in_diag_code = COALESCE(?, in_diag_code),
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			name,
			code,
			name,
			code,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			visitId,
		)
	}

	fun clearDangerLevel(visitId: Long) {
		jdbc.update("UPDATE lmn_visit SET danger_level = NULL WHERE id = ?", visitId)
	}

	/** 取消出院显式清空出院时间：updateVisit 的 COALESCE 表达不了置 NULL。 */
	fun clearOutTime(visitId: Long) {
		jdbc.update("UPDATE lmn_visit SET out_time = NULL WHERE id = ?", visitId)
	}

	private fun bindVisit(
		ps: PreparedStatement,
		patientId: String,
		hisVisitId: String?,
		cureNo: String,
		visitSqNo: String?,
		visitTypeCode: String?,
		visitTypeName: String?,
		status: String,
		deptCode: String?,
		deptName: String?,
		wardCode: String?,
		wardName: String?,
		bedNo: String?,
		roomNo: String?,
		inTime: Instant?,
		outTime: Instant?,
		wardInTime: Instant?,
		inDiag: String?,
		inDiagCode: String?,
		mainDiag: String?,
		mainDiagCode: String?,
		admitSource: String?,
		insuranceType: String?,
		nurseLevel: String?,
		dangerLevel: String?,
		dietCode: String?,
		dietName: String?,
		visitTimes: Int?,
		now: Timestamp,
		actor: AuditActor,
		insert: Boolean,
	) {
		var i = 1
		fun setStr(v: String?) {
			if (v == null) ps.setNull(i++, Types.VARCHAR) else ps.setString(i++, v)
		}
		fun setTs(v: Instant?) {
			if (v == null) ps.setNull(i++, Types.TIMESTAMP) else ps.setTimestamp(i++, Timestamp.from(v))
		}
		ps.setString(i++, patientId)
		setStr(hisVisitId)
		ps.setString(i++, cureNo)
		setStr(visitSqNo)
		setStr(visitTypeCode)
		setStr(visitTypeName)
		ps.setString(i++, status)
		setStr(deptCode)
		setStr(deptName)
		setStr(wardCode)
		setStr(wardName)
		setStr(bedNo)
		setStr(roomNo)
		setTs(inTime)
		setTs(outTime)
		setTs(wardInTime)
		setStr(inDiag)
		setStr(inDiagCode)
		setStr(mainDiag)
		setStr(mainDiagCode)
		setStr(admitSource)
		setStr(insuranceType)
		setStr(nurseLevel)
		setStr(dangerLevel)
		setStr(dietCode)
		setStr(dietName)
		if (visitTimes == null) ps.setNull(i++, Types.INTEGER) else ps.setInt(i++, visitTimes)
		ps.setTimestamp(i++, now)
		if (insert) {
			ps.setTimestamp(i++, now)
			ps.setString(i++, actor.empNo)
			ps.setString(i++, actor.name)
		}
	}
}
