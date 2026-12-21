package com.ljq.nursing.seed

import java.sql.Connection

/**
 * 清空业务运行时数据，保留配置与主数据模板。
 *
 * 保留配置：元数据、系统配置、角色与权限定义、文书模板、UI 布局、
 * 护理计划配置、交班班次模板、质控检查表模板、内置超管。
 *
 * 默认清空：文书填写、任务与计划实例、体征、交班单、医疗组、质控运行数据、
 * HIS 医嘱检验、床旁/发药核对、**病人主数据**（patient/visit/allergy/risk/staff）、
 * **科室病区与非超管账号**。组织与病人可由 HIS 再推。
 *
 * 病人主数据 **不含** 衍生业务（医嘱/床旁/文书填写/任务等）——衍生业务始终清空。
 *
 * 传参保留病人主数据 + 科室病区人员：
 * `NURSING_KEEP_PATIENT_ORG=1`（环境变量或 `-DNURSING_KEEP_PATIENT_ORG=1`），
 * 或直接运行 `gradlew clearBusinessDataKeepPatientOrg`。
 *
 * 运行：`gradlew clearBusinessData`
 * 保留主数据：`gradlew clearBusinessDataKeepPatientOrg`
 * （等价：`pwsh -Command { $env:NURSING_KEEP_PATIENT_ORG='1'; .\gradlew.bat clearBusinessData }`）
 */
fun main() {
	val keepPatientOrg = keepPatientOrgEnabled()
	SeedDb.open(ClearBusinessData::class.java).use { conn ->
		conn.autoCommit = false
		val report = clearBusinessData(conn, keepPatientOrg = keepPatientOrg)
		conn.commit()
		println(report)
	}
}

private object ClearBusinessData

/** 环境变量或 JVM `-D`；`1`/`true`/`yes`/`y` 为开。 */
internal fun keepPatientOrgEnabled(): Boolean {
	val raw = System.getenv("NURSING_KEEP_PATIENT_ORG")
		?: System.getProperty("NURSING_KEEP_PATIENT_ORG")
		?: return false
	val u = raw.trim().uppercase()
	return u == "1" || u == "TRUE" || u == "YES" || u == "Y"
}

internal fun clearBusinessData(conn: Connection, keepPatientOrg: Boolean = false): String {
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
		"模式：清衍生业务；保留病人主数据（patient/visit/allergy/risk/staff）与科室病区人员（NURSING_KEEP_PATIENT_ORG=1）"
	} else {
		"模式：清衍生业务 + 病人主数据 + 科室病区人员（默认）"
	}

	val watch = listOf(
		"lmn_patient",
		"lmn_visit",
		"lmn_sheet_record",
		"lmn_nurse_task",
		"lmn_surgery",
		"lmn_care_plan",
		"his_order",
		"lmn_his_inbound_log",
		"lmn_his_outbound_log",
		"lmn_qc_adverse_event",
		"lmn_qc_check_plan",
		"lmn_qc_checklist",
		"lmn_sys_dept",
		"lmn_sys_metadata",
		"lmn_sys_user",
		"lmn_sheet",
		"lmn_care_tpl",
		"lmn_ui_layout",
	)
	lines += "清理前："
	watch.forEach { t ->
		val n = count(t)
		lines += "  $t = ${if (n < 0) "(无表)" else n}"
	}

	conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=0") }
	try {
		// 文书填写（保留模板）
		del("lmn_sheet_record_detail")
		del("lmn_sheet_record")

		// 护理计划实例与任务（保留 tpl / rule）
		del("lmn_nurse_task")
		del("lmn_surgery")
		del("lmn_blood_event")
		del("lmn_blood_check")
		del("lmn_blood_bag")
		del("lmn_blood_transfusion")
		del("lmn_care_item")
		del("lmn_care_plan")

		// 体征 / 出入量
		del("lmn_vital_item")
		del("lmn_vital_record")

		// 交班单（保留班次模板与病人模型）
		del("lmn_hand_patient")
		del("lmn_hand_shift")

		// 病人主数据（不含医嘱/床旁等衍生；衍生见下文始终清）
		if (keepPatientOrg) {
			lines += "保留病人主数据：lmn_allergy / lmn_visit_risk / lmn_visit_staff / lmn_visit / lmn_patient"
		} else {
			del("lmn_allergy")
			del("lmn_visit_risk")
			del("lmn_visit_staff")
			del("lmn_visit")
			del("lmn_patient")
		}

		// 医疗组
		del("lmn_med_team_member")
		del("lmn_med_team")

		// 质控运行数据（检查表模板保留；病区执行人模板属运行配置一并清）
		del("lmn_qc_check_issue")
		del("lmn_qc_check_score")
		del("lmn_qc_check_record")
		del("lmn_qc_check_plan")
		del("lmn_qc_check_assignee_tpl_item")
		del("lmn_qc_check_assignee_tpl")
		del("lmn_qc_adverse_action")
		del("lmn_qc_adverse_rca")
		del("lmn_qc_adverse_event")
		del("lmn_qc_risk_measure")
		del("lmn_qc_risk_case")
		del("lmn_qc_kpi_value")
		del("lmn_qc_kpi_period")
		// 保留 lmn_qc_kpi_indicator / lmn_qc_kpi_target（院配）

		// 床旁作业（用药/输液/皮试/用血）与发药核对
		del("lmn_bedside_event")
		del("lmn_bedside_work")
		del("lmn_blood_check")

		// HIS 镜像与入站审计
		del("his_lab_result_item")
		del("his_lab_report")
		del("his_exam_report")
		del("his_order")
		del("lmn_his_inbound_log")
		del("lmn_his_outbound_log")

		// 科室与人员
		if (keepPatientOrg) {
			lines += "保留科室病区与非超管账号：lmn_sys_dept / lmn_sys_user（及 role/scope）"
		} else if (tableExists("lmn_sys_user")) {
			conn.createStatement().use { st ->
				st.executeUpdate(
					"""
					DELETE FROM lmn_sys_user_scope
					WHERE user_id IN (SELECT id FROM lmn_sys_user WHERE reserved = 0)
					""".trimIndent(),
				)
				st.executeUpdate(
					"""
					DELETE FROM lmn_sys_user_role
					WHERE user_id IN (SELECT id FROM lmn_sys_user WHERE reserved = 0)
					""".trimIndent(),
				)
			}
			val users = conn.prepareStatement(
				"DELETE FROM lmn_sys_user WHERE reserved = 0",
			).use { it.executeUpdate() }
			lines += "已删除非超管账号 $users"
			conn.createStatement().use { st ->
				st.executeUpdate("UPDATE lmn_sys_user SET default_dept_id = NULL WHERE reserved = 1")
			}
			if (tableExists("lmn_sys_dept")) {
				val depts = conn.createStatement().use { it.executeUpdate("DELETE FROM lmn_sys_dept") }
				lines += "已删除科室/病区 $depts"
			}
		} else if (tableExists("lmn_sys_dept")) {
			val depts = conn.createStatement().use { it.executeUpdate("DELETE FROM lmn_sys_dept") }
			lines += "已删除科室/病区 $depts"
		}

		// 上传登记与登录会话（不动账号）
		del("lmn_upload_resource")
		del("lmn_sys_refresh_token")
	} finally {
		conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=1") }
	}

	lines += "清理后："
	watch.forEach { t ->
		val n = count(t)
		lines += "  $t = ${if (n < 0) "(无表)" else n}"
	}
	lines += "保留：元数据 / 角色权限定义 / 内置超管 / 文书与检查表模板 / UI布局 / 护理计划配置 / 交班班次 / 排班循环模板"
	if (keepPatientOrg) {
		lines += "另保留：病人主数据 + 科室病区人员（衍生业务已清，可继续联调医嘱再推）"
	}
	return lines.joinToString("\n")
}
