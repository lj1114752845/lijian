package com.ljq.nursing.modules.dash.infra

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet

@Repository
class DashProcJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	/**
	 * 调用已校验名的存储过程，返回首个结果集；列别名原样进 Map。
	 * [boundArgs] 仅作 JDBC 绑定参数，禁止拼进 SQL。
	 */
	fun call(procedure: String, boundArgs: List<String>): List<Map<String, String>> {
		val placeholders = if (boundArgs.isEmpty()) "" else boundArgs.joinToString(",") { "?" }
		val sql = "CALL $procedure($placeholders)"
		return jdbc.query(sql, { rs, _ -> mapOpenRow(rs) }, *boundArgs.toTypedArray())
	}

	private fun mapOpenRow(rs: ResultSet): Map<String, String> {
		val meta = rs.metaData
		val out = LinkedHashMap<String, String>()
		for (i in 1..meta.columnCount) {
			val label = meta.getColumnLabel(i)?.trim().orEmpty()
			if (label.isEmpty()) continue
			val raw = rs.getObject(i)
			out[label] = when (raw) {
				null -> ""
				is java.sql.Timestamp -> raw.toLocalDateTime().toString()
				is java.sql.Date -> raw.toLocalDate().toString()
				else -> raw.toString().trim()
			}
		}
		return out
	}
}
