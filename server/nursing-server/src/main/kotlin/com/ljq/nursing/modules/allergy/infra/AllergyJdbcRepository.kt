package com.ljq.nursing.modules.allergy.infra

import com.ljq.nursing.common.audit.AuditActor
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.support.GeneratedKeyHolder
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Statement
import java.sql.Timestamp
import java.time.Instant

@Repository
class AllergyJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class AllergyRow(
		val id: Long,
		val patientId: String?,
		val medicalRecordNo: String,
		val cureNo: String,
		val allergenCode: String,
		val allergenName: String,
		val allergyType: String?,
		val reaction: String?,
		val severityCode: String?,
		val severityName: String?,
		val recordedTime: Instant?,
		val source: String?,
		val status: Int,
	)

	data class VisitContext(
		val visitId: Long,
		val patientId: String,
		val medicalRecordNo: String?,
		val cureNo: String,
		val wardCode: String?,
	)

	fun findVisitByCureNo(cureNo: String): VisitContext? {
		return jdbc.query(
			"""
			SELECT v.id, v.patient_id, p.medical_record_no, v.cure_no, v.ward_code
			FROM lmn_visit v
			INNER JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE v.cure_no = ? LIMIT 1
			""".trimIndent(),
			{ rs, _ ->
				VisitContext(
					visitId = rs.getLong("id"),
					patientId = rs.getString("patient_id"),
					medicalRecordNo = rs.getString("medical_record_no"),
					cureNo = rs.getString("cure_no"),
					wardCode = rs.getString("ward_code"),
				)
			},
			cureNo.trim(),
		).firstOrNull()
	}

	fun listByMedicalRecordNo(mrn: String): List<AllergyRow> {
		return jdbc.query(
			"""
			SELECT id, patient_id, medical_record_no, cure_no, allergen_code, allergen_name,
				allergy_type, reaction, severity_code, severity_name, recorded_time, source, status
			FROM lmn_allergy WHERE medical_record_no = ? AND status = 1
			ORDER BY recorded_time DESC, id DESC
			""".trimIndent(),
			{ rs, _ -> mapAllergy(rs) },
			mrn.trim(),
		)
	}

	fun listByCureNo(cureNo: String): List<AllergyRow> {
		return jdbc.query(
			"""
			SELECT id, patient_id, medical_record_no, cure_no, allergen_code, allergen_name,
				allergy_type, reaction, severity_code, severity_name, recorded_time, source, status
			FROM lmn_allergy WHERE cure_no = ? AND status = 1
			ORDER BY recorded_time DESC, id DESC
			""".trimIndent(),
			{ rs, _ -> mapAllergy(rs) },
			cureNo.trim(),
		)
	}

	fun insert(
		patientId: String?,
		mrn: String,
		cureNo: String,
		allergenCode: String,
		allergenName: String,
		allergyType: String?,
		reaction: String?,
		severityCode: String?,
		severityName: String?,
		actor: AuditActor,
	): Long {
		val key = GeneratedKeyHolder()
		jdbc.update({ con ->
			val ps = con.prepareStatement(
				"""
				INSERT INTO lmn_allergy (
					patient_id, medical_record_no, cure_no, allergen_code, allergen_name,
					allergy_type, reaction, severity_code, severity_name, recorded_time, source, status,
					create_time, create_by, create_name
				) VALUES (?,?,?,?,?,?,?,?,?,?, 'MANUAL', 1, ?, ?, ?)
				""".trimIndent(),
				Statement.RETURN_GENERATED_KEYS,
			)
			ps.setString(1, patientId)
			ps.setString(2, mrn)
			ps.setString(3, cureNo)
			ps.setString(4, allergenCode)
			ps.setString(5, allergenName)
			ps.setString(6, allergyType)
			ps.setString(7, reaction)
			ps.setString(8, severityCode)
			ps.setString(9, severityName)
			ps.setTimestamp(10, Timestamp.from(actor.at))
			ps.setTimestamp(11, Timestamp.from(actor.at))
			ps.setString(12, actor.empNo)
			ps.setString(13, actor.name)
			ps
		}, key)
		return key.key?.toLong() ?: error("insert allergy failed")
	}

	fun voidById(id: Long, actor: AuditActor): Int {
		return jdbc.update(
			"""
			UPDATE lmn_allergy SET status = 0, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = 1
			""".trimIndent(),
			Timestamp.from(actor.at), actor.empNo, actor.name, id,
		)
	}

	/** HIS 全量替换前：作废该病案号下全部有效过敏。 */
	fun deactivateAllByMrn(mrn: String, actor: AuditActor): Int {
		return jdbc.update(
			"""
			UPDATE lmn_allergy SET status = 0, update_time = ?, update_by = ?, update_name = ?
			WHERE medical_record_no = ? AND status = 1
			""".trimIndent(),
			Timestamp.from(actor.at), actor.empNo, actor.name, mrn.trim(),
		)
	}

	/** HIS 作废单条：medical_record_no + allergen_code。 */
	fun deactivateByMrnAndCode(mrn: String, allergenCode: String, actor: AuditActor): Int {
		return jdbc.update(
			"""
			UPDATE lmn_allergy SET status = 0, update_time = ?, update_by = ?, update_name = ?
			WHERE medical_record_no = ? AND allergen_code = ? AND status = 1
			""".trimIndent(),
			Timestamp.from(actor.at), actor.empNo, actor.name, mrn.trim(), allergenCode.trim(),
		)
	}

	/**
	 * HIS 入站 upsert：唯一键 medical_record_no + allergen_code；source 固定 HIS。
	 * @return true 新建，false 更新
	 */
	fun upsertHis(
		patientId: String?,
		mrn: String,
		cureNo: String,
		allergenCode: String,
		allergenName: String,
		allergyType: String?,
		reaction: String?,
		severityCode: String?,
		severityName: String?,
		recordedTime: Instant?,
		actor: AuditActor,
	): Boolean {
		val now = Timestamp.from(actor.at)
		val recorded = Timestamp.from(recordedTime ?: actor.at)
		val exists = jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_allergy WHERE medical_record_no = ? AND allergen_code = ?",
			Int::class.javaObjectType,
			mrn.trim(),
			allergenCode.trim(),
		) ?: 0
		if (exists > 0) {
			jdbc.update(
				"""
				UPDATE lmn_allergy SET
					patient_id = COALESCE(?, patient_id),
					cure_no = ?,
					allergen_name = ?,
					allergy_type = ?,
					reaction = ?,
					severity_code = ?,
					severity_name = ?,
					recorded_time = ?,
					source = 'HIS',
					status = 1,
					update_time = ?, update_by = ?, update_name = ?
				WHERE medical_record_no = ? AND allergen_code = ?
				""".trimIndent(),
				patientId, cureNo.trim(), allergenName, allergyType, reaction,
				severityCode, severityName, recorded,
				now, actor.empNo, actor.name,
				mrn.trim(), allergenCode.trim(),
			)
			return false
		}
		jdbc.update(
			"""
			INSERT INTO lmn_allergy (
				patient_id, medical_record_no, cure_no, allergen_code, allergen_name,
				allergy_type, reaction, severity_code, severity_name, recorded_time, source, status,
				create_time, create_by, create_name
			) VALUES (?,?,?,?,?,?,?,?,?,?, 'HIS', 1, ?, ?, ?)
			""".trimIndent(),
			patientId, mrn.trim(), cureNo.trim(), allergenCode.trim(), allergenName,
			allergyType, reaction, severityCode, severityName, recorded,
			now, actor.empNo, actor.name,
		)
		return true
	}

	fun findById(id: Long): AllergyRow? {
		return jdbc.query(
			"""
			SELECT id, patient_id, medical_record_no, cure_no, allergen_code, allergen_name,
				allergy_type, reaction, severity_code, severity_name, recorded_time, source, status
			FROM lmn_allergy WHERE id = ?
			""".trimIndent(),
			{ rs, _ -> mapAllergy(rs) },
			id,
		).firstOrNull()
	}

	private fun mapAllergy(rs: ResultSet) = AllergyRow(
		id = rs.getLong("id"),
		patientId = rs.getString("patient_id"),
		medicalRecordNo = rs.getString("medical_record_no"),
		cureNo = rs.getString("cure_no"),
		allergenCode = rs.getString("allergen_code"),
		allergenName = rs.getString("allergen_name"),
		allergyType = rs.getString("allergy_type"),
		reaction = rs.getString("reaction"),
		severityCode = rs.getString("severity_code"),
		severityName = rs.getString("severity_name"),
		recordedTime = rs.getTimestamp("recorded_time")?.toInstant(),
		source = rs.getString("source"),
		status = rs.getInt("status"),
	)
}
