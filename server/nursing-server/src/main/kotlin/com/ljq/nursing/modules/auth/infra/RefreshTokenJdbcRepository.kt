package com.ljq.nursing.modules.auth.infra

import com.ljq.nursing.common.audit.AuditActor
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Instant

/**
 * refresh Token 存库。明文 Token 只发给客户端一次，库里是哈希；
 * 退出登录把 revoked 置 1，即使 JWT 没过期也不能再换新 access。
 */
@Repository
class RefreshTokenJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	fun insert(userId: Long, tokenHash: String, expiresAt: Instant, actor: AuditActor) {
		jdbc.update(
			"""
			INSERT INTO lmn_sys_refresh_token (
				user_id, token_hash, expires_at, revoked,
				create_time, create_by, create_name
			)
			VALUES (?, ?, ?, 0, ?, ?, ?)
			""".trimIndent(),
			userId,
			tokenHash,
			Timestamp.from(expiresAt),
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
		)
	}

	fun findActiveUserId(tokenHash: String, now: Instant): Long? {
		val sql = """
			SELECT user_id
			FROM lmn_sys_refresh_token
			WHERE token_hash = ? AND revoked = 0 AND expires_at > ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> rs.getLong(1) }, tokenHash, Timestamp.from(now)).firstOrNull()
	}

	fun revokeHash(tokenHash: String, actor: AuditActor): Int =
		jdbc.update(
			"""
			UPDATE lmn_sys_refresh_token
			SET revoked = 1, update_time = ?, update_by = ?, update_name = ?
			WHERE token_hash = ? AND revoked = 0
			""".trimIndent(),
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			tokenHash,
		)

	fun revokeAllForUser(userId: Long, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_sys_refresh_token
			SET revoked = 1, update_time = ?, update_by = ?, update_name = ?
			WHERE user_id = ? AND revoked = 0
			""".trimIndent(),
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			userId,
		)
	}
}
