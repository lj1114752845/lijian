package com.ljq.nursing.modules.bed.infra

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet

@Repository
class BedJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class WardRow(
		val id: Long,
		val code: String,
		val hisCode: String?,
		val name: String,
		val parentId: Long?,
		val parentCode: String?,
		val parentName: String?,
	)

	data class VisitRow(
		val visitId: Long,
		val patientId: String?,
		val bedNo: String?,
		val patientName: String?,
		val ageText: String?,
		val sex: String?,
		val cureNo: String?,
		val inDiag: String?,
		val mainDiag: String?,
		val inTime: java.time.LocalDateTime?,
		val nurseLevel: String?,
		val status: String,
		val wardCode: String?,
		val wardDeptCode: String?,
		val insuranceType: String?,
		val skinTest: String?,
		val riskTags: String?,
		val deptCode: String?,
		val deptName: String?,
		val admitSource: String?,
		val dangerLevel: String?,
		val dutyDoctorEmpNo: String? = null,
		val dutyDoctorName: String? = null,
		val dutyNurseEmpNo: String? = null,
		val dutyNurseName: String? = null,
	)

	fun findEnabledWards(): List<WardRow> {
		val sql = """
			SELECT w.id, w.code, w.his_code, w.name, w.parent_id, p.code AS parent_code, p.name AS parent_name
			FROM lmn_sys_dept w
			LEFT JOIN lmn_sys_dept p ON p.id = w.parent_id
			WHERE w.enabled = 1 AND UPPER(w.type) = 'WARD'
			ORDER BY COALESCE(p.sort_order, 9999), w.sort_order, w.id
		""".trimIndent()
		return jdbc.query(sql) { rs, _ ->
			WardRow(
				id = rs.getLong("id"),
				code = rs.getString("code") ?: "",
				hisCode = rs.getString("his_code"),
				name = rs.getString("name") ?: "",
				parentId = rs.getObject("parent_id") as Long?,
				parentCode = rs.getString("parent_code"),
				parentName = rs.getString("parent_name"),
			)
		}
	}

	/**
	 * 床位卡就诊：调用 [usp_bed_board_list]；病区 keys 下推为 CSV。
	 * keys 为空直接返回空，避免误查全院。过程体可现场改，契约列见 bed-procedures-mysql.sql。
	 */
	fun findBoardVisits(wardKeys: Collection<String> = emptyList()): List<VisitRow> {
		val keys = wardKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (keys.isEmpty()) return emptyList()
		val csv = keys.joinToString(",")
		return jdbc.query("CALL usp_bed_board_list(?)", { rs, _ -> mapVisit(rs) }, csv)
	}

	/**
	 * 近期出院：调用 [usp_bed_board_recent_out]；出院时间闭区间 [outFrom, outTo]。
	 */
	fun findRecentOutVisits(
		wardKeys: Collection<String>,
		outFrom: java.time.LocalDateTime,
		outTo: java.time.LocalDateTime,
	): List<VisitRow> {
		val keys = wardKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (keys.isEmpty()) return emptyList()
		val csv = keys.joinToString(",")
		return jdbc.query(
			"CALL usp_bed_board_recent_out(?, ?, ?)",
			{ rs, _ -> mapVisit(rs) },
			csv,
			java.sql.Timestamp.valueOf(outFrom),
			java.sql.Timestamp.valueOf(outTo),
		)
	}

	/** 按诊疗号查当前在床就诊（[usp_bed_visit_by_cure]） */
	fun findOnBedVisitByCureNo(cureNo: String): VisitRow? {
		val key = cureNo.trim()
		if (key.isEmpty()) return null
		val rows = jdbc.query("CALL usp_bed_visit_by_cure(?)", { rs, _ -> mapVisit(rs) }, key)
		return rows.firstOrNull()
	}

	private fun mapVisit(rs: ResultSet): VisitRow {
		return VisitRow(
			visitId = rs.getLong("visit_id"),
			patientId = rs.getString("patient_id"),
			bedNo = rs.getString("bed_no"),
			patientName = rs.getString("patient_name"),
			ageText = rs.getString("age_text"),
			sex = rs.getString("sex"),
			cureNo = rs.getString("cure_no"),
			inDiag = rs.getString("in_diag"),
			mainDiag = rs.getString("main_diag"),
			inTime = rs.getTimestamp("in_time")?.toLocalDateTime(),
			nurseLevel = rs.getString("nurse_level"),
			status = rs.getString("status")?.trim().orEmpty(),
			wardCode = rs.getString("ward_code"),
			wardDeptCode = rs.getString("ward_dept_code"),
			insuranceType = rs.getString("insurance_type"),
			// 皮试走文书+出站；床卡 skinTest 槽位固定空串（无就诊摘要列）
			skinTest = null,
			riskTags = rs.getString("risk_tags"),
			deptCode = rs.getString("dept_code"),
			deptName = rs.getString("dept_name"),
			admitSource = rs.getString("admit_source"),
			dangerLevel = rs.getString("danger_level"),
			dutyDoctorEmpNo = rs.getString("duty_doctor_emp_no")?.trim(),
			dutyDoctorName = rs.getString("duty_doctor_name")?.trim(),
			dutyNurseEmpNo = rs.getString("duty_nurse_emp_no")?.trim(),
			dutyNurseName = rs.getString("duty_nurse_name")?.trim(),
		)
	}
}
