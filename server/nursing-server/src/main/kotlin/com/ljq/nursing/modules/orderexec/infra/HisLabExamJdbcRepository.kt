package com.ljq.nursing.modules.orderexec.infra

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.time.Instant

@Repository
class HisLabExamJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class LabReportRow(
		val reportId: String,
		val cureNo: String,
		val applyNo: String?,
		val reportTime: Instant?,
		val labDoctorName: String?,
		val sourceUrl: String?,
	)

	data class LabItemRow(
		val itemCode: String?,
		val itemName: String?,
		val resultValue: String?,
		val resultUnit: String?,
		val refRange: String?,
		val abnormalFlag: String?,
	)

	data class ExamReportRow(
		val reportId: String,
		val cureNo: String,
		val applyNo: String?,
		val examCode: String?,
		val examName: String?,
		val findings: String?,
		val conclusion: String?,
		val reportTime: Instant?,
		val reportDoctorName: String?,
		val reportImageUrl: String?,
		val imageNo: String?,
	)

	fun listLabReports(cureNo: String): List<LabReportRow> {
		return jdbc.query(
			"""
			SELECT report_id, cure_no, apply_no, report_time, lab_doctor_name, source_url
			FROM his_lab_report WHERE cure_no = ?
			ORDER BY report_time DESC, report_id
			""".trimIndent(),
			{ rs, _ ->
				LabReportRow(
					reportId = rs.getString("report_id"),
					cureNo = rs.getString("cure_no"),
					applyNo = rs.getString("apply_no"),
					reportTime = rs.getTimestamp("report_time")?.toInstant(),
					labDoctorName = rs.getString("lab_doctor_name"),
					sourceUrl = rs.getString("source_url"),
				)
			},
			cureNo.trim(),
		)
	}

	/** 一批报告的明细（一次 IN 查询，按 report_id 分组）；无明细的报告不出现在返回 map 里。 */
	fun listLabItemsByReportIds(reportIds: Collection<String>): Map<String, List<LabItemRow>> {
		val ids = reportIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (ids.isEmpty()) return emptyMap()
		val ph = ids.joinToString(",") { "?" }
		val out = LinkedHashMap<String, MutableList<LabItemRow>>()
		jdbc.query(
			"""
			SELECT report_id, item_code, item_name, result_value, result_unit, ref_range, abnormal_flag
			FROM his_lab_result_item WHERE report_id IN ($ph)
			ORDER BY report_id, id
			""".trimIndent(),
			{ rs, _ ->
				out.getOrPut(rs.getString("report_id")) { mutableListOf() }.add(
					LabItemRow(
						itemCode = rs.getString("item_code"),
						itemName = rs.getString("item_name"),
						resultValue = rs.getString("result_value"),
						resultUnit = rs.getString("result_unit"),
						refRange = rs.getString("ref_range"),
						abnormalFlag = rs.getString("abnormal_flag"),
					),
				)
			},
			*ids.toTypedArray(),
		)
		return out
	}

	fun listExamReports(cureNo: String): List<ExamReportRow> {
		return jdbc.query(
			"""
			SELECT report_id, cure_no, apply_no, exam_code, exam_name, findings, conclusion,
				report_time, report_doctor_name, report_image_url, image_no
			FROM his_exam_report WHERE cure_no = ?
			ORDER BY report_time DESC, report_id
			""".trimIndent(),
			{ rs, _ ->
				ExamReportRow(
					reportId = rs.getString("report_id"),
					cureNo = rs.getString("cure_no"),
					applyNo = rs.getString("apply_no"),
					examCode = rs.getString("exam_code"),
					examName = rs.getString("exam_name"),
					findings = rs.getString("findings"),
					conclusion = rs.getString("conclusion"),
					reportTime = rs.getTimestamp("report_time")?.toInstant(),
					reportDoctorName = rs.getString("report_doctor_name"),
					reportImageUrl = rs.getString("report_image_url"),
					imageNo = rs.getString("image_no"),
				)
			},
			cureNo.trim(),
		)
	}
}
