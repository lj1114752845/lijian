package com.ljq.nursing.modules.orderexec.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class SkinTestOutcomeTest {
	@Test
	fun `normalizeResult accepts only canonical codes`() {
		assertEquals(SkinTestOutcome.NEG to "阴性", SkinTestOutcome.normalizeResult("NEG"))
		assertEquals(SkinTestOutcome.POS to "阳性", SkinTestOutcome.normalizeResult("pos"))
		assertEquals(SkinTestOutcome.WEAK_POS to "弱阳性", SkinTestOutcome.normalizeResult("WEAK_POS"))
		assertNull(SkinTestOutcome.normalizeResult("阴性"))
		assertNull(SkinTestOutcome.normalizeResult("+"))
		assertNull(SkinTestOutcome.normalizeResult("NEGATIVE"))
	}

	@Test
	fun `parse requires result and order or plan id`() {
		val parsed = SkinTestOutcome.parse(
			mapOf("result" to "NEG", "hisOrderId" to "O1"),
			emptyMap(),
		)
		assertEquals("NEG", parsed.resultCode)
		assertEquals("O1", parsed.hisOrderId)

		val ex = assertThrows(BizException::class.java) {
			SkinTestOutcome.parse(mapOf("result" to "阴性"), mapOf("hisOrderId" to "O1"))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}
}
