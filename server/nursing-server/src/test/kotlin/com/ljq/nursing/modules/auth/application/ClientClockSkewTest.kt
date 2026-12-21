package com.ljq.nursing.modules.auth.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.Instant

class ClientClockSkewTest {

	private val now = Instant.parse("2026-10-08T06:00:00Z")

	@Test
	fun `accepts epoch millis within five minutes`() {
		ClientClockSkew.requireValid(now.minusSeconds(299).toEpochMilli().toString(), now)
		ClientClockSkew.requireValid(now.plusSeconds(300).toEpochMilli().toString(), now)
	}

	@Test
	fun `accepts iso instant within five minutes`() {
		ClientClockSkew.requireValid(now.minusSeconds(60).toString(), now)
	}

	@Test
	fun `rejects beyond five minutes`() {
		val ex = assertThrows(BizException::class.java) {
			ClientClockSkew.requireValid(now.minusSeconds(301).toEpochMilli().toString(), now)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals(ClientClockSkew.MESSAGE_SKEW, ex.message)
	}

	@Test
	fun `rejects blank`() {
		val ex = assertThrows(BizException::class.java) {
			ClientClockSkew.requireValid("  ", now)
		}
		assertEquals(ClientClockSkew.MESSAGE_MISSING, ex.message)
	}

	@Test
	fun `rejects invalid format`() {
		val ex = assertThrows(BizException::class.java) {
			ClientClockSkew.requireValid("not-a-time", now)
		}
		assertEquals(ClientClockSkew.MESSAGE_INVALID, ex.message)
	}

	@Test
	fun `parse epoch and iso`() {
		assertNotNull(ClientClockSkew.parse("1728360000000"))
		assertNotNull(ClientClockSkew.parse("2026-10-08T06:00:00Z"))
	}
}
