package com.ljq.nursing.modules.qc.infra

import com.ljq.nursing.common.db.MysqlScripts
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * 质控首页看板「新发不良事件」口径必须统一：status NOT IN ('DRAFT', 'RETURNED')。
 * 趋势图 / 查询面板 / 按病区占比 / 汇总四处不得各写一套（双口径会让同一看板数字对不上）。
 */
class QcHomeProcedureScriptTest {

	@Test
	fun `adverse new-count procedures exclude draft and returned`() {
		val raw = javaClass.classLoader
			.getResourceAsStream("db/qc-home-procedures-mysql.sql")!!
			.use { it.readBytes().toString(Charsets.UTF_8) }
		val creates = MysqlScripts.splitProcedures(raw)
			.filter { it.startsWith("CREATE PROCEDURE", ignoreCase = true) }
		for (name in listOf(
			"usp_qc_home_adverse_trend",
			"usp_qc_home_query",
			"usp_qc_home_adverse_ward",
			"usp_qc_home_summary",
		)) {
			val body = creates.firstOrNull { it.contains("CREATE PROCEDURE $name(") }
			assertTrue(body != null, "missing $name")
			assertTrue(body!!.contains("NOT IN ('DRAFT', 'RETURNED')"), "$name 缺统一口径")
			assertFalse(body.contains("status <> 'DRAFT'"), "$name 仍是旧口径")
		}
	}
}