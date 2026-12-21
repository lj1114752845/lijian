package com.ljq.nursing.security

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PublicPathsTest {
	@Test
	fun `skipJwt covers auth endpoints, public prefix and his inbound`() {
		assertTrue(PublicPaths.skipJwt(PublicPaths.AUTH_LOGIN))
		assertTrue(PublicPaths.skipJwt(PublicPaths.AUTH_REFRESH))
		assertTrue(PublicPaths.skipJwt(PublicPaths.AUTH_PASSWORD_KEY))
		assertTrue(PublicPaths.skipJwt(PublicPaths.AUTH_CAPTCHA))
		assertTrue(PublicPaths.skipJwt("/api/public/branding"))
		assertTrue(PublicPaths.skipJwt("/api/public/app-releases/latest"))
		assertTrue(PublicPaths.skipJwt("/api/integration/his/inbound"))
	}

	@Test
	fun `skipJwt leaves business paths, lookalike prefixes and health check to the filter`() {
		assertFalse(PublicPaths.skipJwt("/api/notices/mine"))
		assertFalse(PublicPaths.skipJwt("/api/lookups/depts"))
		// 前缀带尾斜杠：/api/publicity 不是 /api/public/
		assertFalse(PublicPaths.skipJwt("/api/publicity/x"))
		// 探活只放行，不跳过解析（与改造前一致）
		assertFalse(PublicPaths.skipJwt("/"))
	}
}
