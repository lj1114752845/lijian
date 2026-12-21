package com.ljq.nursing.seed

/**
 * 清空并重建 DASH_APP 默认布局（床位卡 + 今日手术/护理待办/床旁待办/风险统计）。
 * 用法：gradlew resetDashAppLayout
 */
fun main() {
	val sql =
		SeedDb::class.java.getResourceAsStream("/db/_dash_app_layout_insert.sql")?.use { it.reader().readText() }
			?: error("缺少 classpath:/db/_dash_app_layout_insert.sql（先跑 tool/_gen_dash_app_layout.mjs）")
	val insert = sql.lineSequence().filterNot { it.trimStart().startsWith("--") }.joinToString("\n").trim()
	SeedDb.open(ResetDashAppLayout::class.java).use { conn ->
		conn.createStatement().use { st ->
			val deleted = st.executeUpdate("DELETE FROM lmn_ui_layout WHERE layout_type = 'DASH_APP'")
			println("deleted DASH_APP rows: $deleted")
			st.executeUpdate(insert)
			println("inserted builtin DASH_APP DEFAULT (bed card + surgery / todo / risk)")
		}
	}
}

class ResetDashAppLayout
