package com.ljq.nursing.modules.surgery.infra

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * 库表浏览器（docs/实施与AI/database/data.js 由 gen-data.js 生成）须收录手术台账，
 * 否则实施/测试在表结构浏览器里查不到 lmn_surgery。
 */
class SurgeryDatabaseDocTest {

	@Test
	fun `database browser includes surgery ledger`() {
		val path = Path.of("../../docs/实施与AI/database/data.js")
		assertTrue(Files.exists(path), "找不到库表浏览器数据：${path.toAbsolutePath()}")
		val raw = Files.readString(path, Charsets.UTF_8)
		assertTrue(raw.contains("t('lmn_surgery'"), "data.js 未收录 lmn_surgery，请补 gen-data.js 登记并重生成")
		assertTrue(raw.contains("his_surgery_id"), "手术表字段未进浏览器")
	}
}
