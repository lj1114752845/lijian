package com.ljq.nursing.modules.label.infra

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet

@Repository
class LabelPrintJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	/**
	 * 标签打印病人行：调用 [usp_label_print_list]；病区 keys CSV 下推。
	 * 空 keys 不 CALL。结果集列别名原样进 Map（绑定字段名）。
	 */
	fun findPrintPatients(wardKeys: Collection<String>): List<Map<String, String>> {
		val keys = wardKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (keys.isEmpty()) return emptyList()
		val csv = keys.joinToString(",")
		return jdbc.query("CALL usp_label_print_list(?)", { rs, _ -> mapOpenRow(rs) }, csv)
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
