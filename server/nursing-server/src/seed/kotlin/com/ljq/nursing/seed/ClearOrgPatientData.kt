package com.ljq.nursing.seed

import com.ljq.nursing.security.ReservedAdmin
import java.sql.Connection

/**
 * 在 [clearBusinessData]（已含病人/就诊）基础上再扫一遍组织与病人表，确保为 0。
 * 保留：Admin、角色权限定义、元数据、文书模板、护理计划配置、交班配置、床卡布局。
 *
 * 日常联调清库：`gradlew clearBusinessData`（含病人）。
 * 运行：`gradlew clearOrgPatientData`
 */
fun main() {
	SeedDb.open(ClearOrgPatientData::class.java).use { conn ->
		conn.autoCommit = false
		val report = clearOrgAndPatients(conn)
		conn.commit()
		println(report)
	}
}

private object ClearOrgPatientData

internal fun clearOrgAndPatients(conn: Connection): String {
	val lines = ArrayList<String>()
	// 本任务目标就是清病人+组织，忽略 NURSING_KEEP_PATIENT_ORG
	lines += clearBusinessData(conn, keepPatientOrg = false)
	lines += "---- 额外清病人与组织 ----"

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

	conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=0") }
	try {
		// clearBusinessData 已清病人；此处再扫一遍，防漏表/历史库残留
		del("lmn_allergy")
		del("lmn_visit_risk")
		del("lmn_visit_staff")
		del("lmn_visit")
		del("lmn_patient")

		del("lmn_sys_user_scope")
		if (tableExists("lmn_sys_user")) {
			conn.createStatement().use {
				it.execute("UPDATE lmn_sys_user SET default_dept_id = NULL")
			}
			lines += "已清空 lmn_sys_user.default_dept_id"
			conn.prepareStatement("DELETE FROM lmn_sys_user WHERE emp_no <> ?").use { ps ->
				ps.setString(1, ReservedAdmin.EMP_NO)
				val n = ps.executeUpdate()
				lines += "已删除非超管账号 $n 个（保留 ${ReservedAdmin.EMP_NO}）"
			}
		}
		del("lmn_sys_dept")
	} finally {
		conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=1") }
	}

	lines += "清理后：lmn_patient=${count("lmn_patient")} lmn_visit=${count("lmn_visit")} lmn_sys_dept=${count("lmn_sys_dept")} lmn_sys_user=${count("lmn_sys_user")}"
	return lines.joinToString("\n")
}
