package com.ljq.nursing.modules.metadata.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RiskTagQcFlagsTest {
	@Test
	fun `isQc accepts QC and QC with full name`() {
		assertTrue(RiskTagQcFlags.isQc("QC"))
		assertTrue(RiskTagQcFlags.isQc("qc"))
		assertTrue(RiskTagQcFlags.isQc("QC:跌倒"))
		assertFalse(RiskTagQcFlags.isQc(null))
		assertFalse(RiskTagQcFlags.isQc(""))
		assertFalse(RiskTagQcFlags.isQc("HIS"))
	}

	@Test
	fun `fullNameSuffix after colon`() {
		assertEquals("跌倒", RiskTagQcFlags.fullNameSuffix("QC:跌倒"))
		assertEquals(null, RiskTagQcFlags.fullNameSuffix("QC"))
		assertEquals(null, RiskTagQcFlags.fullNameSuffix(null))
	}
}
