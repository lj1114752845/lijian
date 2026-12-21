package com.ljq.nursing.modules.handover.infra

import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.LocalDateTime

@Repository
class HandShiftTplJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class TplRow(
		val id: Long,
		val scope: String,
		val wardCode: String,
		val code: String,
		val name: String,
		val sortOrder: Int,
		val startTime: String,
		val endTime: String,
		val enabled: Int,
	)

	fun findById(id: Long): TplRow? {
		val list = jdbc.query(
			"""
			SELECT id, scope, ward_code, code, name, sort_order, start_time, end_time, enabled
			FROM lmn_hand_shift_tpl WHERE id = ?
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			id,
		)
		return list.firstOrNull()
	}

	fun findGlobal(enabledOnly: Boolean = false): List<TplRow> {
		val sql = buildString {
			append(
				"""
				SELECT id, scope, ward_code, code, name, sort_order, start_time, end_time, enabled
				FROM lmn_hand_shift_tpl WHERE scope = 'GLOBAL' AND ward_code = ''
				""".trimIndent(),
			)
			if (enabledOnly) append(" AND enabled = 1")
			append(" ORDER BY sort_order, id")
		}
		return jdbc.query(sql) { rs, _ -> mapRow(rs) }
	}

	fun findByWard(wardCodes: Collection<String>, enabledOnly: Boolean = false): List<TplRow> {
		val codes = wardCodes.map { it.trim() }.filter { it.isNotBlank() }.distinct()
		if (codes.isEmpty()) return emptyList()
		val placeholders = codes.joinToString(",") { "?" }
		val sql = buildString {
			append(
				"""
				SELECT id, scope, ward_code, code, name, sort_order, start_time, end_time, enabled
				FROM lmn_hand_shift_tpl WHERE scope = 'WARD' AND ward_code IN ($placeholders)
				""".trimIndent(),
			)
			if (enabledOnly) append(" AND enabled = 1")
			append(" ORDER BY sort_order, id")
		}
		return jdbc.query(sql, { rs, _ -> mapRow(rs) }, *codes.toTypedArray())
	}

	fun insert(
		scope: String,
		wardCode: String,
		code: String,
		name: String,
		sortOrder: Int,
		startTime: String,
		endTime: String,
		enabled: Int,
		now: LocalDateTime,
		operatorEmp: String,
		operatorName: String,
	): Long {
		val sql = """
			INSERT INTO lmn_hand_shift_tpl (
				scope, ward_code, code, name, sort_order, start_time, end_time, enabled,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
		""".trimIndent()
		return jdbc.insertWithIdentity(sql) { ps ->
			bindInsert(ps, scope, wardCode, code, name, sortOrder, startTime, endTime, enabled, now, operatorEmp, operatorName)
		}
	}

	fun update(
		id: Long,
		code: String,
		name: String,
		sortOrder: Int,
		startTime: String,
		endTime: String,
		enabled: Int,
		now: LocalDateTime,
		operatorEmp: String,
		operatorName: String,
	): Int {
		return jdbc.update(
			"""
			UPDATE lmn_hand_shift_tpl SET
				code = ?, name = ?, sort_order = ?, start_time = ?, end_time = ?, enabled = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			code,
			name,
			sortOrder,
			startTime,
			endTime,
			enabled,
			Timestamp.valueOf(now),
			operatorEmp,
			operatorName,
			id,
		)
	}

	fun deleteById(id: Long): Int = jdbc.update("DELETE FROM lmn_hand_shift_tpl WHERE id = ?", id)

	fun deleteWardTemplates(wardCodes: Collection<String>): Int {
		val codes = wardCodes.map { it.trim() }.filter { it.isNotBlank() }.distinct()
		if (codes.isEmpty()) return 0
		val placeholders = codes.joinToString(",") { "?" }
		return jdbc.update(
			"DELETE FROM lmn_hand_shift_tpl WHERE scope = 'WARD' AND ward_code IN ($placeholders)",
			*codes.toTypedArray(),
		)
	}

	private fun bindInsert(
		ps: PreparedStatement,
		scope: String,
		wardCode: String,
		code: String,
		name: String,
		sortOrder: Int,
		startTime: String,
		endTime: String,
		enabled: Int,
		now: LocalDateTime,
		operatorEmp: String,
		operatorName: String,
	) {
		ps.setString(1, scope)
		ps.setString(2, wardCode)
		ps.setString(3, code)
		ps.setString(4, name)
		ps.setInt(5, sortOrder)
		ps.setString(6, startTime)
		ps.setString(7, endTime)
		ps.setInt(8, enabled)
		ps.setTimestamp(9, Timestamp.valueOf(now))
		ps.setString(10, operatorEmp)
		ps.setString(11, operatorName)
	}

	private fun mapRow(rs: ResultSet) = TplRow(
		id = rs.getLong("id"),
		scope = rs.getString("scope"),
		wardCode = rs.getString("ward_code").orEmpty(),
		code = rs.getString("code"),
		name = rs.getString("name"),
		sortOrder = rs.getInt("sort_order"),
		startTime = rs.getString("start_time"),
		endTime = rs.getString("end_time"),
		enabled = rs.getInt("enabled"),
	)
}
