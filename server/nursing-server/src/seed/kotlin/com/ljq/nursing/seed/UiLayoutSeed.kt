package com.ljq.nursing.seed

import java.sql.Connection

/** QC_HOME / DASH_APP 全局 DEFAULT 种子脚本（classpath:/db/_*_layout_insert.sql）。 */
private val UI_LAYOUT_SEED_SCRIPTS =
	listOf(
		"_qc_home_layout_insert.sql",
		"_dash_app_layout_insert.sql",
	)

internal fun seedUiLayoutDefaults(conn: Connection, owner: Class<*>) {
	for (name in UI_LAYOUT_SEED_SCRIPTS) {
		val sql =
			owner.getResourceAsStream("/db/$name")?.use { it.reader(Charsets.UTF_8).readText() }
				?: error("缺少 classpath:/db/$name")
		val insert =
			sql
				.lineSequence()
				.filterNot { it.trimStart().startsWith("--") }
				.joinToString("\n")
				.trim()
		check(insert.isNotEmpty()) { "$name 无有效 INSERT" }
		conn.createStatement().use { it.executeUpdate(insert) }
		println("已写入布局种子 $name")
	}
}

/** 重建写回时保留的内置默认（GLOBAL + DEFAULT）。 */
internal fun isBuiltinDefaultLayout(layoutType: String, code: String, scope: String): Boolean {
	if (!scope.equals("GLOBAL", ignoreCase = true)) return false
	if (!code.equals("DEFAULT", ignoreCase = true)) return false
	return layoutType.equals("QC_HOME", ignoreCase = true) ||
		layoutType.equals("DASH_APP", ignoreCase = true)
}
