package com.ljq.nursing.seed

import com.ljq.nursing.common.db.MysqlScripts
import java.sql.Connection

/** 按种子脚本安装/覆盖存储过程（不改表）。 */
internal object ProcedureInstaller {
	data class Script(val resource: String, val label: String)

	val ALL: List<Script> = listOf(
		Script("bed-procedures-mysql.sql", "床位卡过程（usp_bed_board_list、usp_bed_board_recent_out、usp_bed_visit_by_cure）"),
		Script("temp-sheet-procedures-mysql.sql", "体温单过程（usp_temp_sheet_week）"),
		Script("label-procedures-mysql.sql", "标签打印过程（usp_label_print_list）"),
		Script(
			"dash-procedures-mysql.sql",
			"大屏假数据过程（usp_fake_dash_today_surgery / nurse_todo / bedside_todo / risk_stats；床位卡仍用 bed-procedures）",
		),
		Script("qc-kpi-procedures-mysql.sql", "质量指标过程（usp_qc_kpi_calc）"),
		Script(
			"qc-home-procedures-mysql.sql",
			"质控首页过程（usp_qc_home_adverse_trend / check_progress / kpi_alert / risk_watch / query）",
		),
	)

	fun installAll(conn: Connection, owner: Class<*> = ProcedureInstaller::class.java) {
		for (script in ALL) {
			install(conn, script.resource, script.label, owner)
		}
	}

	fun install(conn: Connection, resourceName: String, label: String, owner: Class<*>) {
		val raw = owner.getResource("/db/$resourceName")
			?.readText(Charsets.UTF_8)
			?: error("找不到 classpath:/db/$resourceName")
		conn.createStatement().use { stmt ->
			// 过程参数未显式写 COLLATE 时继承会话 collation；先固定为与表一致的 unicode_ci。
			stmt.execute("SET NAMES utf8mb4 COLLATE utf8mb4_unicode_ci")
			for (sql in MysqlScripts.splitProcedures(raw)) {
				try {
					stmt.execute(sql)
				} catch (ex: Exception) {
					error("安装 $resourceName 失败: ${ex.message}\n语句: ${sql.take(200)}")
				}
			}
		}
		println("已安装$label")
	}
}
