package com.ljq.nursing.seed

import java.sql.Connection

/**
 * 清除护理任务与护理计划**运行时**实例，保留文书填写与规则模板。
 *
 * 清：`lmn_nurse_task`、`lmn_surgery`（手术台账，任务的手术外键来源）、`lmn_care_plan`、`lmn_care_item`
 * 保留：`sheet_*`、`lmn_care_tpl` / `lmn_care_tpl_item` / `lmn_care_rule`、病人/账号等
 *
 * 运行：gradlew clearCareRuntimeData
 */
fun main() {
	SeedDb.open(ClearCareRuntimeData::class.java).use { conn ->
		conn.autoCommit = false
		val report = clearCareRuntime(conn)
		conn.commit()
		println(report)
	}
}

private object ClearCareRuntimeData

internal fun clearCareRuntime(conn: Connection): String {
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
	fun exec(sql: String) {
		conn.createStatement().use { it.execute(sql) }
	}

	val before = linkedMapOf(
		"lmn_nurse_task" to count("lmn_nurse_task"),
		"lmn_surgery" to count("lmn_surgery"),
		"lmn_care_plan" to count("lmn_care_plan"),
		"lmn_care_item" to count("lmn_care_item"),
		"lmn_sheet_record(保留)" to count("lmn_sheet_record"),
		"lmn_care_rule(保留)" to count("lmn_care_rule"),
		"lmn_care_tpl(保留)" to count("lmn_care_tpl"),
	)
	lines += "清理前："
	before.forEach { (k, v) -> lines += "  $k = ${if (v < 0) "(无表)" else v}" }

	if (tableExists("lmn_nurse_task")) {
		exec("DELETE FROM lmn_nurse_task")
		lines += "已清空 lmn_nurse_task"
	}
	// 手术台账同属运行时派生：只清任务会留下「无任务却有术标」的半清状态
	if (tableExists("lmn_surgery")) {
		exec("DELETE FROM lmn_surgery")
		lines += "已清空 lmn_surgery"
	}
	if (tableExists("lmn_care_item")) {
		exec("DELETE FROM lmn_care_item")
		lines += "已清空 lmn_care_item"
	}
	if (tableExists("lmn_care_plan")) {
		exec("DELETE FROM lmn_care_plan")
		lines += "已清空 lmn_care_plan"
	}

	lines += "清理后："
	listOf("lmn_nurse_task", "lmn_surgery", "lmn_care_plan", "lmn_care_item", "lmn_sheet_record", "lmn_care_rule", "lmn_care_tpl").forEach { name ->
		val n = count(name)
		lines += "  $name = ${if (n < 0) "(无表)" else n}"
	}
	return lines.joinToString("\n")
}
