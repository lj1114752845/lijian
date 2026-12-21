package com.ljq.nursing.common.exec

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.security.web.AuthCookies
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes

class PcTaskCompleteGuardTest {

	@AfterEach
	fun clearRequest() {
		RequestContextHolder.resetRequestAttributes()
	}

	@Test
	fun `no request context does not block`() {
		val guard = PcTaskCompleteGuard()
		assertFalse(guard.isWebClient())
		guard.assertWebMayComplete()
	}

	@Test
	fun `APP channel not blocked`() {
		bindChannel("APP")
		PcTaskCompleteGuard().assertWebMayComplete()
	}

	@Test
	fun `WEB always blocked for bedside complete`() {
		bindChannel("WEB")
		val ex = assertThrows(BizException::class.java) {
			PcTaskCompleteGuard().assertWebMayComplete()
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `PC channel always blocked for bedside`() {
		bindChannel("PC")
		val ex = assertThrows(BizException::class.java) {
			PcTaskCompleteGuard().assertWebMayComplete()
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `WEB nurse-task allows care evidence forms`() {
		bindChannel("WEB")
		PcTaskCompleteGuard().assertWebMayCompleteNurseTask(hasCareEvidenceForms = true)
	}

	@Test
	fun `WEB nurse-task blocks patrol`() {
		bindChannel("WEB")
		val ex = assertThrows(BizException::class.java) {
			PcTaskCompleteGuard().assertWebMayCompleteNurseTask()
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	private fun bindChannel(channel: String) {
		val req = MockHttpServletRequest()
		req.addHeader(AuthCookies.CHANNEL_HEADER, channel)
		RequestContextHolder.setRequestAttributes(ServletRequestAttributes(req))
	}
}
