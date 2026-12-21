package com.ljq.nursing.seed

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * 体温单演示种子必须写手术台账：usp_temp_sheet_week 的手术日/术后日数
 * 已改从 lmn_surgery 取数，只插 SURGERY 任务的旧造数不再产生手术日。
 */
class SeedTempSheetWeekDemoScriptTest {

	private fun source(): String {
		val path = Path.of("src/seed/kotlin/com/ljq/nursing/seed/SeedTempSheetWeekDemo.kt")
		assertTrue(Files.exists(path), "找不到演示种子：${path.toAbsolutePath()}")
		return Files.readString(path, Charsets.UTF_8)
	}

	@Test
	fun `demo seeds surgery ledger row for temp chart surgery date`() {
		val raw = source()
		assertTrue(
			raw.contains("INSERT INTO lmn_surgery"),
			"演示手术须落 lmn_surgery 台账，否则体温单手术日/术后日数为空",
		)
		assertTrue(raw.contains("DELETE FROM lmn_surgery"), "重跑须先清旧演示台账行")
	}

	@Test
	fun `demo no longer seeds retired surgery task projection`() {
		// his_surgery 已退役：演示只落台账，不再造 SURGERY 任务投影（交班读台账，术前动作由规则派生）
		val raw = source()
		assertTrue(!raw.contains("\"his_surgery\""), "演示不应再造已退役的 his_surgery 任务")
		assertTrue(!raw.contains("'SURGERY',"), "演示不应再插 source_type=SURGERY 任务行")
	}
}
