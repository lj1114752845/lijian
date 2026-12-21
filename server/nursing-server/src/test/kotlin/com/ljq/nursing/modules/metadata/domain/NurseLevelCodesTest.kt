package com.ljq.nursing.modules.metadata.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class NurseLevelCodesTest {
	@Test
	fun `canonical codes pass through`() {
		assertEquals("SPECIAL", NurseLevelCodes.canonicalOrNull("SPECIAL"))
		assertEquals("I", NurseLevelCodes.canonicalOrNull("i"))
		assertEquals("II", NurseLevelCodes.canonicalOrNull("II"))
		assertEquals("III", NurseLevelCodes.canonicalOrNull("iii"))
	}

	@Test
	fun `blank and non-canonical are null`() {
		assertNull(NurseLevelCodes.canonicalOrNull(null))
		assertNull(NurseLevelCodes.canonicalOrNull("  "))
		assertNull(NurseLevelCodes.canonicalOrNull("0"))
		assertNull(NurseLevelCodes.canonicalOrNull("特级"))
		assertNull(NurseLevelCodes.canonicalOrNull("1"))
	}
}
