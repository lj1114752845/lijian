package com.ljq.nursing.security.web

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse

/** Cookie 读写机制；响应整形（hideTokensForWeb）在 auth 模块，见 LoginResponseWebTest。 */
class AuthCookiesTest {

	@Test
	fun `APP channel does not write cookies`() {
		val req = MockHttpServletRequest()
		req.addHeader(AuthCookies.CHANNEL_HEADER, "APP")
		val res = MockHttpServletResponse()
		AuthCookies.write(req, res, "at", "rt")
		assertTrue(res.getHeaders(HttpHeaders.SET_COOKIE).isEmpty())
	}

	@Test
	fun `QC_APP channel does not write cookies`() {
		val req = MockHttpServletRequest()
		req.addHeader(AuthCookies.CHANNEL_HEADER, "QC_APP")
		assertFalse(AuthCookies.isCookieClient(req))
		val res = MockHttpServletResponse()
		AuthCookies.write(req, res, "at", "rt")
		assertTrue(res.getHeaders(HttpHeaders.SET_COOKIE).isEmpty())
	}

	@Test
	fun `WEB writes nursing session cookies without Max-Age`() {
		val req = MockHttpServletRequest()
		req.addHeader(AuthCookies.CHANNEL_HEADER, "WEB")
		val res = MockHttpServletResponse()
		AuthCookies.write(req, res, "at", "rt")
		val headers = res.getHeaders(HttpHeaders.SET_COOKIE)
		assertEquals(2, headers.size)
		assertTrue(headers.any { it.startsWith("${AuthCookies.ACCESS}=") && it.contains("HttpOnly") })
		assertTrue(headers.any { it.startsWith("${AuthCookies.REFRESH}=") })
		assertTrue(headers.none { it.contains("Max-Age=", ignoreCase = true) && !it.contains("Max-Age=-1") })
		assertTrue(headers.all { it.contains("SameSite=Lax") })
	}

	@Test
	fun `QC writes separate cookie names`() {
		val req = MockHttpServletRequest()
		req.addHeader(AuthCookies.CHANNEL_HEADER, "QC")
		val res = MockHttpServletResponse()
		AuthCookies.write(req, res, "at", "rt")
		val headers = res.getHeaders(HttpHeaders.SET_COOKIE)
		assertEquals(2, headers.size)
		assertTrue(headers.any { it.startsWith("${AuthCookies.ACCESS_QC}=") })
		assertTrue(headers.any { it.startsWith("${AuthCookies.REFRESH_QC}=") })
		assertTrue(headers.none { it.startsWith("${AuthCookies.ACCESS}=") })
		assertTrue(headers.none { it.startsWith("${AuthCookies.REFRESH}=") })
	}

	@Test
	fun `DASH writes separate cookie names`() {
		val req = MockHttpServletRequest()
		req.addHeader(AuthCookies.CHANNEL_HEADER, "DASH")
		val res = MockHttpServletResponse()
		AuthCookies.write(req, res, "at", "rt")
		val headers = res.getHeaders(HttpHeaders.SET_COOKIE)
		assertEquals(2, headers.size)
		assertTrue(headers.any { it.startsWith("${AuthCookies.ACCESS_DASH}=") })
		assertTrue(headers.any { it.startsWith("${AuthCookies.REFRESH_DASH}=") })
		assertTrue(headers.none { it.startsWith("${AuthCookies.ACCESS}=") })
		assertTrue(headers.none { it.startsWith("${AuthCookies.REFRESH}=") })
	}

	@Test
	fun `Bearer header wins over cookie`() {
		val req = MockHttpServletRequest()
		req.addHeader(HttpHeaders.AUTHORIZATION, "Bearer from-header")
		req.setCookies(jakarta.servlet.http.Cookie(AuthCookies.ACCESS, "from-cookie"))
		assertEquals("from-header", AuthCookies.accessToken(req))
	}

	@Test
	fun `access falls back to nursing cookie for WEB`() {
		val req = MockHttpServletRequest()
		req.addHeader(AuthCookies.CHANNEL_HEADER, "WEB")
		req.setCookies(jakarta.servlet.http.Cookie(AuthCookies.ACCESS, "ck"))
		assertEquals("ck", AuthCookies.accessToken(req))
	}

	@Test
	fun `QC access reads qc cookie not nursing`() {
		val req = MockHttpServletRequest()
		req.addHeader(AuthCookies.CHANNEL_HEADER, "QC")
		req.setCookies(
			jakarta.servlet.http.Cookie(AuthCookies.ACCESS, "nursing-at"),
			jakarta.servlet.http.Cookie(AuthCookies.ACCESS_QC, "qc-at"),
		)
		assertEquals("qc-at", AuthCookies.accessToken(req))
	}

	@Test
	fun `DASH access reads dash cookie not nursing`() {
		val req = MockHttpServletRequest()
		req.addHeader(AuthCookies.CHANNEL_HEADER, "DASH")
		req.setCookies(
			jakarta.servlet.http.Cookie(AuthCookies.ACCESS, "nursing-at"),
			jakarta.servlet.http.Cookie(AuthCookies.ACCESS_DASH, "dash-at"),
		)
		assertEquals("dash-at", AuthCookies.accessToken(req))
	}

	@Test
	fun `refresh prefers body then channel cookie`() {
		val req = MockHttpServletRequest()
		req.addHeader(AuthCookies.CHANNEL_HEADER, "WEB")
		req.setCookies(jakarta.servlet.http.Cookie(AuthCookies.REFRESH, "cookie-rt"))
		assertEquals("body-rt", AuthCookies.refreshToken(req, "body-rt"))
		assertEquals("cookie-rt", AuthCookies.refreshToken(req, "  "))
	}

	@Test
	fun `clear only drops current channel cookies`() {
		val req = MockHttpServletRequest()
		req.addHeader(AuthCookies.CHANNEL_HEADER, "QC")
		val res = MockHttpServletResponse()
		AuthCookies.clear(req, res)
		val headers = res.getHeaders(HttpHeaders.SET_COOKIE)
		assertEquals(2, headers.size)
		assertTrue(headers.all { it.contains("Max-Age=0") })
		assertTrue(headers.any { it.startsWith("${AuthCookies.ACCESS_QC}=") })
		assertTrue(headers.any { it.startsWith("${AuthCookies.REFRESH_QC}=") })
		assertTrue(headers.none { it.startsWith("${AuthCookies.ACCESS}=") })
	}

	@Test
	fun `https from forwarded proto`() {
		val req = MockHttpServletRequest()
		req.addHeader("X-Forwarded-Proto", "https")
		assertTrue(AuthCookies.isHttps(req))
		assertFalse(AuthCookies.isHttps(MockHttpServletRequest()))
	}

	@Test
	fun `missing access returns null`() {
		assertNull(AuthCookies.accessToken(MockHttpServletRequest()))
	}
}
