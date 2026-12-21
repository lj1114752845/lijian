package com.ljq.nursing.common.jsonata

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JsonataEvalTest {
	private val eval = JsonataEval(jacksonObjectMapper())

	@Test
	fun `boolean and path`() {
		val input = mapOf(
			"taskSourceType" to "HIS_EXEC",
			"payload" to mapOf("skinTestRequired" to true),
		)
		assertTrue(eval.evaluateBoolean("""taskSourceType = "HIS_EXEC" and payload.skinTestRequired = true""", input))
		assertFalse(eval.evaluateBoolean("""taskSourceType = "HIS_EXEC" and payload.skinTestRequired = true""", mapOf(
			"taskSourceType" to "HIS_EXEC",
			"payload" to mapOf("skinTestRequired" to false),
		)))
	}

	@Test
	fun `exists function on inbound data`() {
		val input = mapOf("Data" to mapOf("planName" to "术后康复计划", "content" to "x"))
		assertTrue(eval.evaluateBoolean("""${'$'}exists(Data.planName)""", input))
		assertFalse(eval.evaluateBoolean("""${'$'}exists(Data.missing)""", input))
	}

	@Test
	fun `array literal`() {
		val node = eval.evaluate("""[{"type":"applyTpl","tpl":"SKIN_RESULT_CARE"}]""", emptyMap<String, Any?>())
		assertTrue(node.isArray)
		assertEquals(1, node.size())
		assertEquals("applyTpl", node[0].path("type").asText())
	}
}
