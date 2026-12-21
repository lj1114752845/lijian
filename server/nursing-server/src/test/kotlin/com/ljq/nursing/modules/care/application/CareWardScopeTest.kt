package com.ljq.nursing.modules.care.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CareWardScopeTest {

	@Test
	fun `normalize blank and star to all`() {
		assertEquals("*", CareWardScope.normalize(null))
		assertEquals("*", CareWardScope.normalize("  "))
		assertEquals("*", CareWardScope.normalize("*"))
		assertEquals("*", CareWardScope.normalize("A,*,B"))
	}

	@Test
	fun `normalize multi ward dedupes case-insensitively`() {
		assertEquals("NFK01,nk1w", CareWardScope.normalize(" NFK01 , nk1w , NFK01 "))
	}

	@Test
	fun `normalize rejects oversized`() {
		val tooLong = (1..80).joinToString(",") { "WARD_$it" }
		assertThrows(IllegalArgumentException::class.java) {
			CareWardScope.normalize(tooLong)
		}
	}

	@Test
	fun `matches all and multi`() {
		assertTrue(CareWardScope.matches("*", "NFK01"))
		assertTrue(CareWardScope.matches("*", null))
		assertTrue(CareWardScope.matches("NFK01,NK1W", "nfk01"))
		assertFalse(CareWardScope.matches("NFK01,NK1W", "OTHER"))
		assertFalse(CareWardScope.matches("NFK01", null))
	}
}
