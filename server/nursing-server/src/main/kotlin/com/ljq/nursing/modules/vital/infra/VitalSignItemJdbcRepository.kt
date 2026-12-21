package com.ljq.nursing.modules.vital.infra

import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.math.BigDecimal
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.LocalDateTime

@Repository
class VitalSignItemJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class Row(
		val id: Long,
		val code: String,
		val name: String,
		val kind: String,
		val unit: String?,
		val valueMin: BigDecimal?,
		val valueMax: BigDecimal?,
		val sortOrder: Int,
		val enabled: Int,
	)

	fun listAll(): List<Row> =
		jdbc.query(
			"""
			SELECT id, code, name, kind, unit, value_min, value_max, sort_order, enabled
			FROM lmn_vital_sign_item
			ORDER BY sort_order, id
			""".trimIndent(),
		) { rs, _ -> mapRow(rs) }

	fun listEnabled(): List<Row> =
		jdbc.query(
			"""
			SELECT id, code, name, kind, unit, value_min, value_max, sort_order, enabled
			FROM lmn_vital_sign_item
			WHERE enabled = 1
			ORDER BY sort_order, id
			""".trimIndent(),
		) { rs, _ -> mapRow(rs) }

	fun deleteAll() {
		jdbc.update("DELETE FROM lmn_vital_sign_item")
	}

	fun insert(
		code: String,
		name: String,
		kind: String,
		unit: String?,
		valueMin: BigDecimal?,
		valueMax: BigDecimal?,
		sortOrder: Int,
		enabled: Int,
		now: LocalDateTime,
		operatorEmp: String,
		operatorName: String,
	): Long {
		val sql = """
			INSERT INTO lmn_vital_sign_item (
				code, name, kind, unit, value_min, value_max, sort_order, enabled,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
		""".trimIndent()
		return jdbc.insertWithIdentity(sql) { ps ->
			ps.setString(1, code)
			ps.setString(2, name)
			ps.setString(3, kind)
			ps.setString(4, unit)
			ps.setBigDecimal(5, valueMin)
			ps.setBigDecimal(6, valueMax)
			ps.setInt(7, sortOrder)
			ps.setInt(8, enabled)
			ps.setTimestamp(9, Timestamp.valueOf(now))
			ps.setString(10, operatorEmp)
			ps.setString(11, operatorName)
		}
	}

	private fun mapRow(rs: ResultSet) = Row(
		id = rs.getLong("id"),
		code = rs.getString("code"),
		name = rs.getString("name"),
		kind = rs.getString("kind"),
		unit = rs.getString("unit"),
		valueMin = rs.getBigDecimal("value_min"),
		valueMax = rs.getBigDecimal("value_max"),
		sortOrder = rs.getInt("sort_order"),
		enabled = rs.getInt("enabled"),
	)
}
