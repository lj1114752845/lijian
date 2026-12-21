package com.ljq.nursing.seed

import java.sql.Connection

/**
 * 清空可再从 HIS 推入的业务运行时（默认含病人/就诊），便于 mock/HIS 全量再推。
 *
 * 清空：病人就诊、过敏风险、医嘱/发药/检验检查、入出站流水、输血案卷、
 * 护理任务与计划实例、体征、文书填写、交班单、医疗组、质控运行数据。
 *
 * 保留：科室病区、账号权限、文书/护理/交班/质控模板、系统配置、床旁 phase_def。
 *
 * 保留已推送病人与科室病区状态：
 * `NURSING_KEEP_PATIENT_ORG=1`（环境变量或 `-DNURSING_KEEP_PATIENT_ORG=1`），
 * 或直接运行 `gradlew clearHisClinicalRepushKeepPatient`；此时不清
 * lmn_patient / lmn_visit / lmn_allergy / lmn_visit_risk，在院/床位/病区状态原样保留。
 *
 * 运行：`gradlew clearHisClinicalRepush`
 * 保留病人：`gradlew clearHisClinicalRepushKeepPatient`
 */
fun main() {
	val keepPatientOrg = keepPatientOrgEnabled()
	SeedDb.open(ClearHisClinicalRepush::class.java).use { conn ->
		conn.autoCommit = false
		val report = clearHisClinicalRepush(conn, keepPatientOrg = keepPatientOrg)
		conn.commit()
		println(report)
	}
}

private object ClearHisClinicalRepush

internal fun clearHisClinicalRepush(conn: Connection, keepPatientOrg: Boolean = false): String {
	val lines = ArrayList<String>()
	fun tableExists(name: String): Boolean {
		conn.prepareStatement(
			"""
			SELECT COUNT(1) FROM information_schema.tables
			WHERE table_schema = DATABASE() AND table_name = ?
			""".trimIndent(),
		).use { ps ->
			ps.setString(1, name)
			ps.executeQuery().use { rs ->
				rs.next()
				return rs.getInt(1) > 0
			}
		}
	}
	fun count(name: String): Int {
		if (!tableExists(name)) return -1
		conn.createStatement().use { st ->
			st.executeQuery("SELECT COUNT(1) FROM `$name`").use { rs ->
				rs.next()
				return rs.getInt(1)
			}
		}
	}
	fun del(name: String) {
		if (!tableExists(name)) {
			lines += "跳过 $name（无表）"
			return
		}
		val before = count(name)
		conn.createStatement().use { it.execute("DELETE FROM `$name`") }
		lines += "已清空 $name（原 $before 行）"
	}

	lines += if (keepPatientOrg) {
		"模式：清临床业务；保留已推送病人（patient/visit/allergy/risk）与科室病区状态"
	} else {
		"模式：清临床业务 + 病人就诊（默认）"
	}

	val watch = listOf(
		"his_order",
		"lmn_his_inbound_log",
		"lmn_his_outbound_log",
		"lmn_bedside_work",
		"lmn_bedside_event",
		"lmn_blood_event",
		"lmn_blood_check",
		"lmn_blood_bag",
		"lmn_blood_transfusion",
		"lmn_nurse_task",
		"lmn_surgery",
		"lmn_care_plan",
		"lmn_sheet_record",
		"lmn_hand_shift",
		"lmn_allergy",
		"lmn_visit_risk",
		"lmn_vital_item",
		"lmn_vital_record",
		"lmn_patient",
		"lmn_visit",
		"lmn_sys_dept",
		"lmn_sys_user",
	)
	lines += "清理前："
	watch.forEach { t ->
		val n = count(t)
		lines += "  $t = ${if (n < 0) "(无表)" else n}"
	}

	conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=0") }
	try {
		del("lmn_bedside_event")
		del("lmn_bedside_work")
		del("lmn_blood_event")
		del("lmn_blood_check")
		del("lmn_blood_bag")
		del("lmn_blood_transfusion")

		del("his_lab_result_item")
		del("his_lab_report")
		del("his_exam_report")
		del("his_order")
		del("lmn_his_inbound_log")
		del("lmn_his_outbound_log")

		del("lmn_nurse_task")
		del("lmn_surgery")
		del("lmn_care_item")
		del("lmn_care_plan")

		// 病人主数据：保留模式下来自 HIS 的推送结果，不重推
		if (keepPatientOrg) {
			lines += "保留病人与科室病区状态：lmn_allergy / lmn_visit_risk / lmn_visit / lmn_patient / lmn_sys_dept"
		} else {
			del("lmn_allergy")
			del("lmn_visit_risk")
		}
		del("lmn_vital_item")
		del("lmn_vital_record")

		del("lmn_sheet_record_detail")
		del("lmn_sheet_record")
		del("lmn_hand_patient")
		del("lmn_hand_shift")
		del("lmn_med_team_member")
		del("lmn_med_team")

		del("lmn_qc_check_issue")
		del("lmn_qc_check_score")
		del("lmn_qc_check_record")
		del("lmn_qc_check_plan")
		del("lmn_qc_adverse_action")
		del("lmn_qc_adverse_rca")
		del("lmn_qc_adverse_event")
		del("lmn_qc_risk_measure")
		del("lmn_qc_risk_case")
		del("lmn_qc_kpi_value")
		del("lmn_qc_kpi_period")

		if (!keepPatientOrg) {
			del("lmn_visit")
			del("lmn_patient")
		}
	} finally {
		conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=1") }
	}

	lines += "清理后："
	watch.forEach { t ->
		val n = count(t)
		lines += "  $t = ${if (n < 0) "(无表)" else n}"
	}
	lines += "保留：科室账号 / 模板配置（文书·护理·交班·质控）"
	if (keepPatientOrg) {
		lines += "另保留：已推送病人 + 就诊（含在院/床位/病区状态），无需重推"
	}
	return lines.joinToString("\n")
}
