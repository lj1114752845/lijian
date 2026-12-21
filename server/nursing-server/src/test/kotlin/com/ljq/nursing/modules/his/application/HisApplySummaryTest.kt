package com.ljq.nursing.modules.his.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class HisApplySummaryTest {
	@Test
	fun `allRuleTriggers merges single and list`() {
		val a = HisRuleTrigger("CRITICAL_RAISED", "P1", "1", "C1")
		val b = HisRuleTrigger("ORDER_EXEC_PLAN", "P2", "2", "C2")
		val s = HisApplySummary(created = 1, ruleTrigger = a, ruleTriggers = listOf(b))
		assertEquals(listOf(a, b), s.allRuleTriggers())
	}

	@Test
	fun `withTrigger and withTriggers`() {
		val t = HisRuleTrigger("BLOOD_ISSUE", "P1", null, "C1", mapOf("bagNo" to "B1"))
		val s = HisApplySummary(updated = 1).withTrigger(t)
		assertEquals(listOf(t), s.allRuleTriggers())
		val t2 = HisRuleTrigger("ORDER_EXEC_PLAN", "P1", null, "C1")
		assertEquals(2, s.withTriggers(listOf(t2)).allRuleTriggers().size)
	}
}
