package com.ljq.nursing.security.jwt

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.config.JwtProperties
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Duration

/**
 * JwtService：签发与解析主路径；类型错用 / 篡改拒绝。
 */
class JwtServiceTest {

	private lateinit var jwt: JwtService

	@BeforeEach
	fun setUp() {
		jwt = JwtService(
			JwtProperties(
				secret = "unit-test-jwt-secret-at-least-32-bytes!!",
				issuer = "lijian-nursing-test",
				accessTokenTtl = Duration.ofMinutes(30),
				refreshTokenTtl = Duration.ofDays(1),
			),
		)
	}

	@Test
	fun `access token roundtrip`() {
		val token = jwt.issueAccessToken(1001L, "N001")
		val subject = jwt.parseAccessToken(token)
		assertEquals(1001L, subject.userId)
		assertEquals("N001", subject.empNo)
		assertTrue(subject.tokenId.isNotBlank())
	}

	@Test
	fun `refresh token cannot be parsed as access`() {
		val refresh = jwt.issueRefreshToken(1001L, "N001")
		val ex = assertThrows(BizException::class.java) {
			jwt.parseAccessToken(refresh)
		}
		assertEquals(ApiCodes.UNAUTHORIZED, ex.code)
	}

	@Test
	fun `tampered token rejected`() {
		val token = jwt.issueAccessToken(1L, "N001")
		val bad = token.dropLast(4) + "xxxx"
		val ex = assertThrows(BizException::class.java) {
			jwt.parseAccessToken(bad)
		}
		assertEquals(ApiCodes.UNAUTHORIZED, ex.code)
	}
}
