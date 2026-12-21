package com.ljq.nursing.seed

/**
 * 清空并重建 QC_HOME 布局为「仅 1 个通用图表面板」（不兼容旧写死部件）。
 * 用法：gradlew resetQcHomeLayout
 */
fun main() {
	val sql =
		SeedDb::class.java.getResourceAsStream("/db/_qc_home_layout_insert.sql")?.use { it.reader().readText() }
			?: error("缺少 classpath:/db/_qc_home_layout_insert.sql（先跑 tool/_gen_qc_home_layout.mjs）")
	val insert = sql.lineSequence().filterNot { it.trimStart().startsWith("--") }.joinToString("\n").trim()
	SeedDb.open(ResetQcHomeLayout::class.java).use { conn ->
		conn.createStatement().use { st ->
			val deleted = st.executeUpdate("DELETE FROM lmn_ui_layout WHERE layout_type = 'QC_HOME'")
			println("deleted QC_HOME rows: $deleted")
			st.executeUpdate(insert)
			println("inserted builtin QC_HOME DEFAULT (daily dashboard)")
		}
	}
}

class ResetQcHomeLayout
