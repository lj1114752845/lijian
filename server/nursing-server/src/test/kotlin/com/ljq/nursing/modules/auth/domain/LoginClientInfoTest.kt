package com.ljq.nursing.modules.auth.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockHttpServletRequest

class LoginClientInfoTest {

	@Test
	fun `first forwarded ip takes leftmost`() {
		assertEquals("10.1.2.3", LoginClientInfo.firstForwardedIp("10.1.2.3, 10.0.0.1"))
		assertNull(LoginClientInfo.firstForwardedIp("  "))
	}

	@Test
	fun `chrome windows is web`() {
		val p = LoginClientInfo.parseUserAgent(
			"Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
		)
		assertEquals("WEB", p.deviceType)
		assertEquals("WEB", p.channel)
		assertEquals("Windows", p.osName)
		assertEquals("Chrome", p.browserName)
	}

	@Test
	fun `iphone safari is ios web`() {
		val p = LoginClientInfo.parseUserAgent(
			"Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1",
		)
		assertEquals("IOS", p.deviceType)
		assertEquals("WEB", p.channel)
		assertEquals("iOS", p.osName)
		assertEquals("Safari", p.browserName)
	}

	@Test
	fun `flutter dart is app`() {
		val p = LoginClientInfo.parseUserAgent("Dart/3.5 (dart:io)")
		assertEquals("APP", p.channel)
		assertEquals("Flutter", p.browserName)
	}

	@Test
	fun `QC channel header is kept for audit`() {
		val req = MockHttpServletRequest()
		req.addHeader("X-Client-Channel", "QC")
		req.addHeader("User-Agent", "Mozilla/5.0 Chrome/120.0.0.0")
		assertEquals("QC", LoginClientInfo.from(req).clientChannel)
	}

	@Test
	fun `DASH channel header is kept for audit`() {
		val req = MockHttpServletRequest()
		req.addHeader("X-Client-Channel", "DASH")
		req.addHeader("User-Agent", "Mozilla/5.0 Chrome/120.0.0.0")
		assertEquals("DASH", LoginClientInfo.from(req).clientChannel)
	}

	@Test
	fun `QC_APP channel header is kept for audit`() {
		val req = MockHttpServletRequest()
		req.addHeader("X-Client-Channel", "QC_APP")
		req.addHeader("User-Agent", "Dart/3.5 (dart:io)")
		assertEquals("QC_APP", LoginClientInfo.from(req).clientChannel)
	}
}
