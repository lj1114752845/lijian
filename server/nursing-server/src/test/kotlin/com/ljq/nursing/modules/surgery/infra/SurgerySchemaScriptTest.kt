package com.ljq.nursing.modules.surgery.infra

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * 手术台账 DDL 约定（审查规则 2.6）：
 * status 是统一结论码（-1 未结束 / 1 已完成 / 2 已取消），三值闭合、由 CHECK 守住；
 * HIS 厂家的字符串状态码只在 SurgeryStatuses 归一，不得落库。
 * seed 资源不在 test classpath，按 Gradle 项目目录读源文件。
 */
class SurgerySchemaScriptTest {

	private fun script(): String {
		val path = Path.of("src/seed/resources/db/surgery-schema-mysql.sql")
		assertTrue(Files.exists(path), "找不到手术建表脚本：${path.toAbsolutePath()}")
		return Files.readString(path, Charsets.UTF_8)
	}

	@Test
	fun `status is conclusion code locked to work status set`() {
		val raw = script()
		assertTrue(raw.contains("ck_lmn_surgery_status"), "结论码须由 CHECK 守住，防止写入无效码：$raw")
		assertTrue(
			Regex("""CHECK\s*\(\s*status\s+IN\s*\(\s*-1\s*,\s*1\s*,\s*2\s*\)\s*\)""").containsMatchIn(raw),
			"手术结论码只有 -1/1/2（与 WorkStatus 一致）",
		)
	}

	@Test
	fun `vendor status strings are not stored as enum`() {
		val raw = script()
		// HIS 原始码（SCHEDULED/IN_PROGRESS/COMPLETED/CANCELLED）只在应用层归一，不落列
		assertFalse(
			Regex("""'(?i)(SCHEDULED|IN_PROGRESS|COMPLETED|CANCELLED|FINISHED)'""").containsMatchIn(raw),
			"台账 status 不得存厂家字符串枚举，归一在 SurgeryStatuses",
		)
	}

	@Test
	fun `idempotency unique key stays per visit`() {
		val raw = script()
		assertTrue(raw.contains("UNIQUE INDEX uk_lmn_surgery_his ON lmn_surgery (cure_no, his_surgery_id)"))
	}
}
