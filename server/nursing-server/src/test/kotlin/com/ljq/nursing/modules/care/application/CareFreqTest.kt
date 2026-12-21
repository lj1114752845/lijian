package com.ljq.nursing.modules.care.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class CareFreqTest {

	@Test
	fun `normalize accepts q interval and ST`() {
		assertEquals("q2h", CareFreq.normalize("q2h"))
		assertEquals("q12h", CareFreq.normalize("Q12H"))
		assertEquals("q24h", CareFreq.normalize("q24h"))
		assertEquals("q30m", CareFreq.normalize("q30m"))
		assertEquals("90", CareFreq.normalize("90"))
		assertEquals("ST", CareFreq.normalize("st"))
	}

	@Test
	fun `normalize accepts CV06 named codes and TID QN`() {
		assertEquals("QD", CareFreq.normalize("qd"))
		assertEquals("BID", CareFreq.normalize("BID"))
		assertEquals("TID", CareFreq.normalize("tid"))
		assertEquals("QID", CareFreq.normalize("QID"))
		assertEquals("HS", CareFreq.normalize("Hs"))
		assertEquals("QOD", CareFreq.normalize("qod"))
		assertEquals("QW", CareFreq.normalize("qw"))
		assertEquals("BIW", CareFreq.normalize("biw"))
		assertEquals("QN", CareFreq.normalize("qn"))
	}

	@Test
	fun `normalize rejects product-only and once nr aliases`() {
		for (code in listOf("GEN", "gen", "once", "nr", "ONCE", "NR")) {
			val ex = assertThrows(BizException::class.java) { CareFreq.normalize(code) }
			assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		}
	}

	@Test
	fun `intervalMinutes for q codes`() {
		assertEquals(120, CareFreq.intervalMinutes("q2h"))
		assertEquals(720, CareFreq.intervalMinutes("q12h"))
		assertEquals(1440, CareFreq.intervalMinutes("q24h"))
		assertEquals(30, CareFreq.intervalMinutes("q30m"))
		assertNull(CareFreq.intervalMinutes("ST"))
		assertNull(CareFreq.intervalMinutes(""))
	}

	@Test
	fun `intervalMinutes for named national codes`() {
		assertEquals(1440, CareFreq.intervalMinutes("QD"))
		assertEquals(1440, CareFreq.intervalMinutes("QN"))
		assertEquals(1440, CareFreq.intervalMinutes("HS"))
		assertEquals(720, CareFreq.intervalMinutes("BID"))
		assertEquals(480, CareFreq.intervalMinutes("TID"))
		assertEquals(360, CareFreq.intervalMinutes("QID"))
		assertEquals(2880, CareFreq.intervalMinutes("QOD"))
		assertEquals(10080, CareFreq.intervalMinutes("QW"))
		assertEquals(5040, CareFreq.intervalMinutes("BIW"))
	}
}
