package com.ljq.nursing.journey

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component

/**
 * 旅程测前置：清空业务运行时（含病人/就诊），保留元数据/科室/账号/模板（对齐 clearBusinessData）。
 * 故意不依赖 seed 源码集，便于 @SpringBootTest 直接调用。
 */
@Component
class JourneyCleanup(
	private val jdbc: JdbcTemplate,
) {
	fun clearBusinessData() {
		val tables = listOf(
			"lmn_sheet_record_detail",
			"lmn_sheet_record",
			"lmn_nurse_task",
			"lmn_bedside_event",
			"lmn_bedside_work",
			"lmn_blood_event",
			"lmn_blood_check",
			"lmn_blood_bag",
			"lmn_blood_transfusion",
			"lmn_care_item",
			"lmn_care_plan",
			"lmn_vital_item",
			"lmn_vital_record",
			"lmn_hand_patient",
			"lmn_hand_shift",
			"lmn_allergy",
			"lmn_visit_risk",
			"lmn_visit_staff",
			"lmn_visit",
			"lmn_patient",
			"lmn_med_team_member",
			"lmn_med_team",
			"lmn_qc_kpi_value",
			"lmn_qc_kpi_period",
			"lmn_qc_risk_measure",
			"lmn_qc_risk_case",
			"lmn_qc_adverse_action",
			"lmn_qc_adverse_rca",
			"lmn_qc_adverse_event",
			"his_lab_result_item",
			"his_lab_report",
			"his_exam_report",
			"his_order",
			"lmn_his_inbound_log",
			"his_inbound_event",
			"lmn_his_outbound_log",
			"lmn_upload_resource",
			"lmn_sys_refresh_token",
		)
		jdbc.execute("SET FOREIGN_KEY_CHECKS=0")
		try {
			for (t in tables) {
				if (!tableExists(t)) continue
				jdbc.update("DELETE FROM `$t`")
			}
		} finally {
			jdbc.execute("SET FOREIGN_KEY_CHECKS=1")
		}
	}

	private fun tableExists(name: String): Boolean {
		val n = jdbc.queryForObject(
			"""
			SELECT COUNT(1) FROM information_schema.tables
			WHERE table_schema = DATABASE() AND table_name = ?
			""".trimIndent(),
			Int::class.java,
			name,
		) ?: 0
		return n > 0
	}
}
