package com.ljq.nursing.modules.logretain.infra
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Instant

@Repository
class LogRetainJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	companion object {
		private const val BATCH = 1000
	}

	fun deleteInboundOlderThan(cutoff: Instant): Int {
		val ts = Timestamp.from(cutoff)
		return deleteInBatches("DELETE FROM lmn_his_inbound_log WHERE received_at < ? LIMIT $BATCH", ts)
	}

	fun deleteOutboundOlderThan(cutoff: Instant): Int {
		val ts = Timestamp.from(cutoff)
		return deleteInBatches("DELETE FROM lmn_his_outbound_log WHERE create_time < ? LIMIT $BATCH", ts)
	}

	fun deleteLoginOlderThan(cutoff: Instant): Int {
		val ts = Timestamp.from(cutoff)
		return deleteInBatches("DELETE FROM lmn_sys_login_log WHERE login_time < ? LIMIT $BATCH", ts)
	}

	fun deleteRefreshTokenOlderThan(cutoff: Instant): Int {
		val ts = Timestamp.from(cutoff)
		var total = 0
		while (true) {
			val n = jdbc.update(
				"""
				DELETE FROM lmn_sys_refresh_token
				WHERE expires_at < ? OR (revoked = 1 AND COALESCE(update_time, create_time) < ?)
				LIMIT $BATCH
				""".trimIndent(),
				ts,
				ts,
			)
			total += n
			if (n == 0) break
		}
		return total
	}

	private fun deleteInBatches(sql: String, cutoff: Timestamp): Int {
		var total = 0
		while (true) {
			val n = jdbc.update(sql, cutoff)
			total += n
			if (n == 0) break
		}
		return total
	}
}
