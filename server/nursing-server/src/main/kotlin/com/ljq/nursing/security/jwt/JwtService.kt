package com.ljq.nursing.security.jwt

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.config.JwtProperties
import io.jsonwebtoken.Claims
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Keys
import org.springframework.stereotype.Service
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.util.Date
import java.util.UUID
import javax.crypto.SecretKey

/** 解析后的 Token 主体：谁登录的。权限不在 Token 里。 */
data class TokenSubject(
	val userId: Long,
	val empNo: String,
	val tokenId: String,
)

/**
 * 签发、解析 JWT。Token 里只放 uid / 工号 / 类型，不放权限列表；
 * 权限每次请求由 [JwtAuthFilter] 查库刷新，改角色后不必等 Token 过期。
 */
@Service
class JwtService(
	private val props: JwtProperties,
) {
	private val key: SecretKey = hmacKey(props.secret)

	/** 短 Token，请求头 `Authorization: Bearer ...` 用，默认 8 小时。 */
	fun issueAccessToken(userId: Long, empNo: String): String {
		return buildToken(userId, empNo, TYPE_ACCESS, props.accessTokenTtl)
	}

	/** 长 Token，只用于 /api/auth/refresh，默认 7 天；库里存哈希可作废。 */
	fun issueRefreshToken(userId: Long, empNo: String): String {
		return buildToken(userId, empNo, TYPE_REFRESH, props.refreshTokenTtl)
	}

	fun parseAccessToken(token: String): TokenSubject {
		return parse(token, TYPE_ACCESS)
	}

	fun parseRefreshToken(token: String): TokenSubject {
		return parse(token, TYPE_REFRESH)
	}

	fun accessExpiresInSeconds(): Long {
		return props.accessTokenTtl.seconds
	}

	fun refreshExpiresAt(from: Instant = Instant.now()): Instant {
		return from.plus(props.refreshTokenTtl)
	}

	private fun buildToken(
		userId: Long,
		empNo: String,
		type: String,
		ttl: java.time.Duration,
	): String {
		val now = Instant.now()
		return Jwts.builder()
			.id(UUID.randomUUID().toString())
			.issuer(props.issuer)
			.subject(empNo)
			.claim("uid", userId)
			.claim("typ", type)
			.issuedAt(Date.from(now))
			.expiration(Date.from(now.plus(ttl)))
			.signWith(key)
			.compact()
	}

	private fun parse(token: String, expectedType: String): TokenSubject {
		val claims: Claims = try {
			Jwts.parser()
				.verifyWith(key)
				.requireIssuer(props.issuer)
				.build()
				.parseSignedClaims(token)
				.payload
		} catch (_: Exception) {
			throw BizException.unauthorized("未登录或登录已过期")
		}
		if (claims["typ"] != expectedType) {
			throw BizException.unauthorized("未登录或登录已过期")
		}
		val userId = (claims["uid"] as? Number)?.toLong() ?: throw BizException.unauthorized()
		val empNo = claims.subject ?: throw BizException.unauthorized()
		val tokenId = claims.id.orEmpty()
		return TokenSubject(userId = userId, empNo = empNo, tokenId = tokenId)
	}

	private fun hmacKey(secret: String): SecretKey {
		val digest = MessageDigest.getInstance("SHA-256")
		val bytes = digest.digest(secret.toByteArray(StandardCharsets.UTF_8))
		return Keys.hmacShaKeyFor(bytes)
	}

	companion object {
		const val TYPE_ACCESS = "access"
		const val TYPE_REFRESH = "refresh"
	}
}
