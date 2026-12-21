package com.ljq.nursing.modules.vital.infra

import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.math.BigDecimal
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.LocalDateTime

@Repository
class VitalDayItemJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class Row(
		val id: Long,
		val code: String,
		val name: String,
		val widget: String,
		val source: String,
		val chartKey: String?,
		val mapping: String?,
		val unit: String?,
		val valueMin: BigDecimal?,
		val valueMax: BigDecimal?,
		val span: String,
		val sortOrder: Int,
		val enabled: Int,
		val suggestOptions: String?,
	)

	fun listAll(): List<Row> {
		return jdbc.query(
			"""
			SELECT id, code, name, widget, source, chart_key, mapping, unit, value_min, value_max,
				span, sort_order, enabled, suggest_options
			FROM lmn_vital_day_item
			ORDER BY sort_order, id
			""".trimIndent(),
		) { rs, _ -> mapRow(rs) }
	}

	fun listEnabled(): List<Row> {
		return jdbc.query(
			"""
			SELECT id, code, name, widget, source, chart_key, mapping, unit, value_min, value_max,
				span, sort_order, enabled, suggest_options
			FROM lmn_vital_day_item
			WHERE enabled = 1
			ORDER BY sort_order, id
			""".trimIndent(),
		) { rs, _ -> mapRow(rs) }
	}

	fun deleteAll() {
		jdbc.update("DELETE FROM lmn_vital_day_item")
	}

	fun insert(
		code: String,
		name: String,
		widget: String,
		source: String,
		chartKey: String?,
		mapping: String?,
		unit: String?,
		valueMin: BigDecimal?,
		valueMax: BigDecimal?,
		span: String,
		sortOrder: Int,
		enabled: Int,
		suggestOptions: String?,
		now: LocalDateTime,
		operatorEmp: String,
		operatorName: String,
	): Long {
		val sql = """
			INSERT INTO lmn_vital_day_item (
				code, name, widget, source, chart_key, mapping, unit, value_min, value_max,
				span, sort_order, enabled, suggest_options,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
		""".trimIndent()
		return jdbc.insertWithIdentity(sql) { ps ->
			ps.setString(1, code)
			ps.setString(2, name)
			ps.setString(3, widget)
			ps.setString(4, source)
			ps.setString(5, chartKey)
			ps.setString(6, mapping)
			ps.setString(7, unit)
			ps.setBigDecimal(8, valueMin)
			ps.setBigDecimal(9, valueMax)
			ps.setString(10, span)
			ps.setInt(11, sortOrder)
			ps.setInt(12, enabled)
			ps.setString(13, suggestOptions)
			ps.setTimestamp(14, Timestamp.valueOf(now))
			ps.setString(15, operatorEmp)
			ps.setString(16, operatorName)
		}
	}

	private fun mapRow(rs: ResultSet) = Row(
		id = rs.getLong("id"),
		code = rs.getString("code"),
		name = rs.getString("name"),
		widget = rs.getString("widget"),
		source = rs.getString("source"),
		chartKey = rs.getString("chart_key"),
		mapping = rs.getString("mapping"),
		unit = rs.getString("unit"),
		valueMin = rs.getBigDecimal("value_min"),
		valueMax = rs.getBigDecimal("value_max"),
		span = rs.getString("span"),
		sortOrder = rs.getInt("sort_order"),
		enabled = rs.getInt("enabled"),
		suggestOptions = rs.getString("suggest_options"),
	)
}
