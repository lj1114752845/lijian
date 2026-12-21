package com.ljq.nursing.modules.handover.application.validation

import com.ljq.nursing.common.exception.BizException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalTime

class HandShiftValidatorTest {
	@Test
	fun `parseModelFields keeps configured order labels and first duplicate`() {
		val fields = HandShiftValidator.parseModelFields(
			"""[
				{"code":"situation","required":true},
				{"code":"unknown","required":true},
				{"code":"background","required":false},
				{"code":"situation","required":false}
			]""".trimIndent(),
		)

		assertEquals(listOf("situation", "background"), fields.map { it.code })
		assertEquals(listOf("现状(S)", "背景(B)"), fields.map { it.label })
		assertTrue(fields.first().required)
	}

	@Test
	fun `parseModelFields returns empty for malformed or non-array json`() {
		assertTrue(HandShiftValidator.parseModelFields("not-json").isEmpty())
		assertTrue(HandShiftValidator.parseModelFields("""{"code":"situation"}""").isEmpty())
	}

	@Test
	fun `normalizeTemplateCode trims uppercases and validates alphabet`() {
		assertEquals("DAY_1-A", HandShiftValidator.normalizeTemplateCode(" day_1-a "))
		assertTrue(assertThrows(BizException::class.java) { HandShiftValidator.normalizeTemplateCode(" ") }.message!!.contains("不能为空"))
		assertTrue(assertThrows(BizException::class.java) { HandShiftValidator.normalizeTemplateCode("bad code") }.message!!.contains("仅支持"))
		assertTrue(assertThrows(BizException::class.java) { HandShiftValidator.normalizeTemplateCode("A".repeat(33)) }.message!!.contains("32"))
	}

	@Test
	fun `normalizeClock accepts single digit hour and rejects invalid time`() {
		assertEquals(LocalTime.of(8, 5), HandShiftValidator.parseClock("8:05"))
		assertEquals("8:05", HandShiftValidator.normalizeClock(" 8:05 "))
		assertTrue(assertThrows(BizException::class.java) { HandShiftValidator.normalizeClock("25:00") }.message!!.contains("HH:mm"))
	}

	@Test
	fun `parseDate and summary validation preserve error messages`() {
		assertTrue(assertThrows(BizException::class.java) { HandShiftValidator.parseDate("2026/09/14") }.message!!.contains("yyyy-MM-dd"))
		assertTrue(assertThrows(BizException::class.java) { HandShiftValidator.validateSummary(null) }.message!!.contains("缺少综述"))
		assertTrue(assertThrows(BizException::class.java) { HandShiftValidator.validateSummary("x".repeat(2001)) }.message!!.contains("2000"))
		assertEquals("病区平稳", HandShiftValidator.validateSummary("病区平稳"))
	}
}
