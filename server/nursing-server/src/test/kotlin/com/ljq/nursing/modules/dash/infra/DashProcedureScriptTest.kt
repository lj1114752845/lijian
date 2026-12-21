package com.ljq.nursing.modules.dash.infra

import com.ljq.nursing.common.db.MysqlScripts
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DashProcedureScriptTest {

	@Test
	fun `dash procedure script creates fake data procs only`() {
		val raw = javaClass.classLoader
			.getResourceAsStream("db/dash-procedures-mysql.sql")!!
			.use { it.readBytes().toString(Charsets.UTF_8) }
		val parts = MysqlScripts.splitProcedures(raw)
		val creates = parts.filter { it.startsWith("CREATE PROCEDURE", ignoreCase = true) }
		assertTrue(parts.any { it.startsWith("DROP PROCEDURE", ignoreCase = true) })
		assertEquals(4, creates.size)
		assertTrue(creates.all { it.contains("usp_fake_dash_") })
		for (name in listOf(
			"usp_fake_dash_today_surgery",
			"usp_fake_dash_nurse_todo",
			"usp_fake_dash_bedside_todo",
			"usp_fake_dash_risk_stats",
		)) {
			assertTrue(raw.contains(name), "missing $name")
		}
		// 旧真实大屏过程必须被清理，不再创建。
		assertTrue(raw.contains("DROP PROCEDURE IF EXISTS usp_dash_nurse_tasks"))
		assertFalse(creates.any { it.contains("CREATE PROCEDURE usp_dash_") })
		assertTrue(raw.contains("p_ward_keys"))
		assertFalse(raw.contains("lmn_nurse_task"))
		assertFalse(raw.contains("his_order"))
		assertFalse(raw.contains("lmn_vital_item"))
		assertTrue(!Regex("""(?i)^\s*DELIMITER\b""", RegexOption.MULTILINE).containsMatchIn(raw))
	}
}
