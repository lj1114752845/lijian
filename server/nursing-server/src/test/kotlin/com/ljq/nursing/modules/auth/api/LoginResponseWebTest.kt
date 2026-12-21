package com.ljq.nursing.modules.auth.api

import com.ljq.nursing.modules.auth.api.dto.CurrentUserVo
import com.ljq.nursing.modules.auth.api.dto.LoginResponse
import com.ljq.nursing.security.web.AuthCookies
import com.ljq.nursing.security.web.DataScope
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockHttpServletRequest

class LoginResponseWebTest {

	@Test
	fun `WEB response hides tokens`() {
		val req = MockHttpServletRequest()
		req.addHeader(AuthCookies.CHANNEL_HEADER, "WEB")
		val hidden = hideTokensForWeb(req, sampleSession())
		assertEquals("", hidden.accessToken)
		assertEquals("", hidden.refreshToken)
		assertEquals("N1", hidden.user.empNo)
	}

	@Test
	fun `QC response hides tokens`() {
		val req = MockHttpServletRequest()
		req.addHeader(AuthCookies.CHANNEL_HEADER, "QC")
		val hidden = hideTokensForWeb(req, sampleSession())
		assertEquals("", hidden.accessToken)
		assertEquals("", hidden.refreshToken)
	}

	@Test
	fun `APP response keeps tokens`() {
		val req = MockHttpServletRequest()
		req.addHeader(AuthCookies.CHANNEL_HEADER, "APP")
		val kept = hideTokensForWeb(req, sampleSession())
		assertEquals("at", kept.accessToken)
		assertEquals("rt", kept.refreshToken)
	}

	@Test
	fun `QC_APP response keeps tokens`() {
		val req = MockHttpServletRequest()
		req.addHeader(AuthCookies.CHANNEL_HEADER, "QC_APP")
		val kept = hideTokensForWeb(req, sampleSession())
		assertEquals("at", kept.accessToken)
		assertEquals("rt", kept.refreshToken)
	}

	private fun sampleSession() = LoginResponse(
		accessToken = "at",
		refreshToken = "rt",
		expiresIn = 60,
		user = CurrentUserVo(
			id = 1,
			empNo = "N1",
			name = "护士",
			reserved = false,
			roles = emptyList(),
			permissions = emptyList(),
			dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
			defaultDeptId = null,
			defaultDeptName = null,
		),
	)
}
