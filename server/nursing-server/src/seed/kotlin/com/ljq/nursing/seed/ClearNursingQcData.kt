package com.ljq.nursing.seed

import java.sql.Connection

/**
 * 清空护理与质控**运行时**业务数据；**保留病人/就诊**及配置模板。
 *
 * 清：文书填写、护理计划/任务、体征、交班单、排班事实、质控检查/不良/高危/KPI、通知、上传登记。
 * 保留：病人/就诊/过敏/就诊风险、科室账号、HIS 镜像、文书/检查表/护理规则等模板。
 *
 * 运行：`gradlew clearNursingQcData`
 */
fun main() {
	SeedDb.open(ClearNursingQcData::class.java).use { conn ->
		conn.autoCommit = false
		val report = clearNursingQcData(conn)
		conn.commit()
		println(report)
	}
}

private object ClearNursingQcData

internal fun clearNursingQcData(conn: Connection): String {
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

	val watch = listOf(
		"lmn_patient",
		"lmn_visit",
		"lmn_allergy",
		"lmn_visit_risk",
		"lmn_sheet_record",
		"lmn_nurse_task",
		"lmn_care_plan",
		"lmn_vital_item",
		"lmn_vital_record",
		"lmn_qc_adverse_event",
		"lmn_qc_check_plan",
		"lmn_qc_risk_case",
		"lmn_qc_kpi_value",
		"lmn_sys_dept",
		"lmn_sys_user",
		"his_order",
	)
	lines += "清理前："
	watch.forEach { t ->
		val n = count(t)
		lines += "  $t = ${if (n < 0) "(无表)" else n}"
	}

	conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=0") }
	try {
		// 护理运行时
		del("lmn_sheet_record_detail")
		del("lmn_sheet_record")
		del("lmn_nurse_task")
		del("lmn_care_item")
		del("lmn_care_plan")
		del("lmn_vital_item")
		del("lmn_vital_record")
		del("lmn_hand_patient")
		del("lmn_hand_shift")

		// 质控运行时（检查表模板 / 执行人模板保留）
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
		// 保留 lmn_qc_kpi_indicator / lmn_qc_kpi_target（院配，非运行时）

		// 业务通知与上传登记（证据/附件指向已清业务）
		del("lmn_app_notice_read")
		del("lmn_app_notice_recipient")
		del("lmn_app_notice")
		del("lmn_upload_resource")
	} finally {
		conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=1") }
	}

	lines += "清理后："
	watch.forEach { t ->
		val n = count(t)
		lines += "  $t = ${if (n < 0) "(无表)" else n}"
	}
	lines += "保留：病人/就诊/过敏/就诊风险、科室账号、HIS、文书与检查表模板、护理规则/交班班次/排班循环模板"
	return lines.joinToString("\n")
}
