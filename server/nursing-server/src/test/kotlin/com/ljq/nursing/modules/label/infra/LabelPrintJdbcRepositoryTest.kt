package com.ljq.nursing.modules.label.infra

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper

@ExtendWith(MockitoExtension::class)
class LabelPrintJdbcRepositoryTest {

	@Mock
	lateinit var jdbc: JdbcTemplate

	@Test
	fun `findPrintPatients empty keys skips CALL`() {
		val repo = LabelPrintJdbcRepository(jdbc)
		assertTrue(repo.findPrintPatients(emptyList()).isEmpty())
		verify(jdbc, never()).query(any(String::class.java), any(RowMapper::class.java), any())
	}

	@Test
	fun `findPrintPatients calls usp_label_print_list with CSV`() {
		whenever(
			jdbc.query(
				eq("CALL usp_label_print_list(?)"),
				any(RowMapper::class.java),
				any(),
			),
		).thenReturn(emptyList<Map<String, String>>())

		val repo = LabelPrintJdbcRepository(jdbc)
		repo.findPrintPatients(listOf("NK1W", "NK0101", " NK1W "))

		val csv = argumentCaptor<String>()
		verify(jdbc).query(
			eq("CALL usp_label_print_list(?)"),
			any(RowMapper::class.java),
			csv.capture(),
		)
		assertEquals("NK1W,NK0101", csv.firstValue)
	}

	@Test
	fun `label procedures script splits`() {
		val raw = javaClass.classLoader
			.getResourceAsStream("db/label-procedures-mysql.sql")!!
			.use { it.readBytes().toString(Charsets.UTF_8) }
		val parts = com.ljq.nursing.common.db.MysqlScripts.splitProcedures(raw)
		assertTrue(parts.any { it.startsWith("DROP PROCEDURE", ignoreCase = true) })
		assertEquals(1, parts.count { it.startsWith("CREATE PROCEDURE", ignoreCase = true) })
	}

	@Test
	fun `label procedures script normalizes gender with unknown fallback`() {
		val raw = javaClass.classLoader
			.getResourceAsStream("db/label-procedures-mysql.sql")!!
			.use { it.readBytes().toString(Charsets.UTF_8) }
		// sex_code 优先归一，sex 原文兜底；不可判一律未知，不得打成男
		assertTrue(raw.contains("p.sex_code"), "性别须优先按 sex_code 归一")
		assertTrue(raw.contains("'unknown'"), "gender 缺 unknown 中性值")
		assertTrue(raw.contains("'未知'"), "genderText 缺 未知 文案")
		assertFalse(raw.contains("CASE WHEN p.sex = '女' THEN 'female' ELSE 'male' END"), "仍是二值兜底男")
		assertFalse(raw.contains("CASE WHEN p.sex = '女' THEN '女' ELSE '男' END"), "仍是二值兜底男")
		val parts = com.ljq.nursing.common.db.MysqlScripts.splitProcedures(raw)
		assertEquals(1, parts.count { it.startsWith("CREATE PROCEDURE", ignoreCase = true) })
	}
}
