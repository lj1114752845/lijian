package com.ljq.nursing.modules.sheet.infra

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Instant

/** 护士个人文书使用次数（评估页目录「常用」）。 */
@Repository
class SheetUsageJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class UsageRow(
		val userCode: String,
		val sheetCode: String,
		val useCount: Int,
		val lastUsedAt: Instant,
	)

	fun bump(userCode: String, sheetCode: String) {
		val user = userCode.trim()
		val code = sheetCode.trim()
		if (user.isEmpty() || code.isEmpty()) return
		val sql = """
			INSERT INTO lmn_sheet_usage (user_code, sheet_code, use_count, last_used_at)
			VALUES (?, ?, 1, ?)
			ON DUPLICATE KEY UPDATE
				use_count = use_count + 1,
				last_used_at = VALUES(last_used_at)
		""".trimIndent()
		jdbc.update(sql, user, code, Timestamp.from(Instant.now()))
	}

	fun listTopByUser(userCode: String, limit: Int): List<UsageRow> {
		val user = userCode.trim()
		if (user.isEmpty() || limit <= 0) return emptyList()
		val sql = """
			SELECT user_code, sheet_code, use_count, last_used_at
			FROM lmn_sheet_usage
			WHERE user_code = ?
			ORDER BY use_count DESC, last_used_at DESC
			LIMIT ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ ->
			UsageRow(
				userCode = rs.getString("user_code"),
				sheetCode = rs.getString("sheet_code"),
				useCount = rs.getInt("use_count"),
				lastUsedAt = rs.getTimestamp("last_used_at").toInstant(),
			)
		}, user, limit)
	}
}
