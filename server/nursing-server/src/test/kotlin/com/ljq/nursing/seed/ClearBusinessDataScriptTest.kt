package com.ljq.nursing.seed

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * 手工清库脚本与 Gradle clearBusinessData 同口径：
 * 手术台账与任务同属业务数据，白名单有表就必须有对应 CALL，
 * 否则清完留下「无任务却有术标/手术日」的半清状态。
 */
class ClearBusinessDataScriptTest {

	private fun script(): String {
		val path = Path.of("src/seed/resources/db/clear-business-data-mysql.sql")
		assertTrue(Files.exists(path), "找不到清库脚本：${path.toAbsolutePath()}")
		return Files.readString(path, Charsets.UTF_8)
	}

	@Test
	fun `surgery ledger is actually called not only whitelisted`() {
		val raw = script()
		assertTrue(raw.contains("WHEN 'lmn_surgery' THEN DELETE FROM lmn_surgery;"))
		assertTrue(
			raw.contains("CALL sp_clear_table_if_exists('lmn_surgery');"),
			"白名单含 lmn_surgery 但缺少 CALL，手工清库会漏清手术台账",
		)
	}

	@Test
	fun `surgery cleared after nurse task to keep reference order`() {
		val raw = script()
		val taskAt = raw.indexOf("CALL sp_clear_table_if_exists('lmn_nurse_task');")
		val surgeryAt = raw.indexOf("CALL sp_clear_table_if_exists('lmn_surgery');")
		assertTrue(taskAt >= 0 && surgeryAt > taskAt, "应先清任务再清手术台账")
	}
}
