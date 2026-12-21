package com.ljq.nursing.modules.patient.infra.core

import com.ljq.nursing.common.audit.AuditActor
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.LocalDate

/** 患者主数据唯一 SQL 入口。 */
@Repository
class CorePatientJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	fun upsertPatient(
		patientId: String,
		medicalRecordNo: String?,
		name: String,
		sex: String?,
		sexCode: String?,
		birthDate: LocalDate?,
		ageText: String?,
		phone: String?,
		idNo: String?,
		sensitivity: String?,
		actor: AuditActor,
	): Boolean {
		val exists = findPatientExists(patientId)
		val now = Timestamp.from(actor.at)
		if (!exists) {
			jdbc.update(
				"""
				INSERT INTO lmn_patient (
					patient_id, medical_record_no, name, sex, sex_code, birth_date, age_text,
					phone, id_no, sensitivity, create_time, create_by, create_name
				) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
				""".trimIndent(),
				patientId, medicalRecordNo, name, sex, sexCode,
				birthDate?.let { java.sql.Date.valueOf(it) }, ageText,
				phone, idNo, sensitivity,
				now, actor.empNo, actor.name,
			)
			return true
		}
		jdbc.update(
			"""
			UPDATE lmn_patient SET
				medical_record_no = COALESCE(?, medical_record_no),
				name = ?,
				sex = COALESCE(?, sex),
				sex_code = COALESCE(?, sex_code),
				birth_date = COALESCE(?, birth_date),
				age_text = COALESCE(?, age_text),
				phone = COALESCE(?, phone),
				id_no = COALESCE(?, id_no),
				sensitivity = COALESCE(?, sensitivity),
				update_time = ?, update_by = ?, update_name = ?
			WHERE patient_id = ?
			""".trimIndent(),
			medicalRecordNo, name, sex, sexCode,
			birthDate?.let { java.sql.Date.valueOf(it) }, ageText,
			phone, idNo, sensitivity,
			now, actor.empNo, actor.name, patientId,
		)
		return false
	}

	private fun findPatientExists(patientId: String): Boolean {
		val n = jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_patient WHERE patient_id = ?",
			Int::class.javaObjectType,
			patientId,
		) ?: 0
		return n > 0
	}
}
