package com.ljq.nursing.modules.asr.api.dto

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class AsrFieldRequestJsonTest {

	private val objectMapper = jacksonObjectMapper()

	@Test
	fun `解析 number 与 text`() {
		val fields: List<AsrFieldRequest> = objectMapper.readValue(
			"""[{"key":"体温","type":"number","min":34,"max":42},{"key":"备注","type":"text"}]""",
			object : TypeReference<List<AsrFieldRequest>>() {},
		)
		assertEquals(AsrFieldType.NUMBER, fields[0].type)
		assertEquals(BigDecimal("34"), fields[0].min)
		assertEquals(BigDecimal("42"), fields[0].max)
		assertEquals(AsrFieldType.TEXT, fields[1].type)
	}

	@Test
	fun `省略 type 默认 number`() {
		val fields: List<AsrFieldRequest> = objectMapper.readValue(
			"""[{"key":"体温","min":34}]""",
			object : TypeReference<List<AsrFieldRequest>>() {},
		)
		assertEquals(AsrFieldType.NUMBER, fields[0].type)
	}
}
