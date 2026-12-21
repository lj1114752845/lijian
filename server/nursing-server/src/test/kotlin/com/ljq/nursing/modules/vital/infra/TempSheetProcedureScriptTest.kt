package com.ljq.nursing.modules.vital.infra

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TempSheetProcedureScriptTest {

	@Test
	fun `temp sheet procedure script splits into drop and create`() {
		val raw = javaClass.classLoader
			.getResourceAsStream("db/temp-sheet-procedures-mysql.sql")!!
			.use { it.readBytes().toString(Charsets.UTF_8) }
		val parts = com.ljq.nursing.common.db.MysqlScripts.splitProcedures(raw)
		assertTrue(parts.any { it.startsWith("DROP PROCEDURE", ignoreCase = true) })
		assertEquals(1, parts.count { it.startsWith("CREATE PROCEDURE", ignoreCase = true) })
		assertTrue(parts.any { it.contains("usp_temp_sheet_week", ignoreCase = true) })
		assertTrue(raw.contains("p_cure_no"))
		assertTrue(raw.contains("p_start_date"))
		assertTrue(raw.contains("AS spo2"))
		assertTrue(raw.contains("AS slot_index") || raw.contains("slot_index"))
		assertTrue(raw.contains("group_id"))
		// 体征坐标结果不再 rn=1 丢历史（日项目 day_items 仍可按 code 取最新）
		assertTrue(raw.contains("GROUP BY d, h, group_id"))
		assertTrue(raw.contains("utf8mb4_unicode_ci"))
		assertTrue(raw.contains("drainage_ml") || raw.contains("'drainage'"))
		assertTrue(raw.contains("surgery_date"))
		// 手术日改查手术台账（一台手术一行），不再从 lmn_nurse_task 反推
		assertTrue(raw.contains("lmn_surgery"))
		assertTrue(!raw.contains("source_type = 'SURGERY'"))
		// 尿量走 day 项 urine → urine_volume_ml，不再输出独立 urine 列占位
		assertTrue(raw.contains("urine_volume_ml"))
		assertTrue(raw.contains("chart_key = 'urine'") || raw.contains("chart_key='urine'"))
		assertTrue(!Regex("""'post_op'""").containsMatchIn(raw))
	}
}
