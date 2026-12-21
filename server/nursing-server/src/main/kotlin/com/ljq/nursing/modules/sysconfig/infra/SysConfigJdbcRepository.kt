package com.ljq.nursing.modules.sysconfig.infra

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.support.GeneratedKeyHolder
import org.springframework.stereotype.Repository
import java.sql.Statement
import java.sql.Timestamp
import java.time.Instant

@Repository
class SysConfigJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class ConfigRow(
		val id: Long,
		val enabled: Int,
		val cfgGroup: String,
		val cfgKey: String,
		val cfgValue: String?,
		val name: String,
		val remark: String?,
		val sortNo: Int,
		val createTime: Instant?,
		val createName: String?,
		val updateTime: Instant?,
		val updateName: String?,
	)

	private val selectCols =
		"id, enabled, cfg_group, cfg_key, cfg_value, name, remark, sort_no, create_time, create_name, update_time, update_name"

	fun findById(id: Long): ConfigRow? =
		jdbc.query(
			"SELECT $selectCols FROM lmn_sys_config WHERE id = ?",
			{ rs, _ -> mapRow(rs) },
			id,
		).firstOrNull()

	fun findEnabled(group: String, key: String): ConfigRow? =
		jdbc.query(
			"""
			SELECT $selectCols FROM lmn_sys_config
			WHERE cfg_group = ? AND cfg_key = ? AND enabled = 1
			LIMIT 1
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			group,
			key,
		).firstOrNull()

	fun listAllEnabled(): List<ConfigRow> =
		jdbc.query(
			"""
			SELECT $selectCols FROM lmn_sys_config WHERE enabled = 1
			ORDER BY cfg_group, sort_no, cfg_key
			""".trimIndent(),
		) { rs, _ -> mapRow(rs) }

	fun listEnabledByGroup(group: String): List<ConfigRow> =
		jdbc.query(
			"""
			SELECT $selectCols FROM lmn_sys_config
			WHERE enabled = 1 AND cfg_group = ?
			ORDER BY sort_no, cfg_key
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			group.trim(),
		)

	fun count(group: String?): Long {
		if (group.isNullOrBlank()) {
			return jdbc.queryForObject("SELECT COUNT(1) FROM lmn_sys_config", Long::class.javaObjectType) ?: 0L
		}
		return jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_sys_config WHERE cfg_group = ?",
			Long::class.javaObjectType,
			group.trim(),
		) ?: 0L
	}

	fun list(group: String?, limit: Int, offset: Int): List<ConfigRow> {
		val g = group?.trim()?.ifBlank { null }
		return if (g == null) {
			jdbc.query(
				"""
				SELECT $selectCols FROM lmn_sys_config
				ORDER BY cfg_group, sort_no, cfg_key
				LIMIT ? OFFSET ?
				""".trimIndent(),
				{ rs, _ -> mapRow(rs) },
				limit,
				offset,
			)
		} else {
			jdbc.query(
				"""
				SELECT $selectCols FROM lmn_sys_config
				WHERE cfg_group = ?
				ORDER BY sort_no, cfg_key
				LIMIT ? OFFSET ?
				""".trimIndent(),
				{ rs, _ -> mapRow(rs) },
				g,
				limit,
				offset,
			)
		}
	}

	fun listGroups(): List<String> =
		jdbc.query(
			"""
			SELECT DISTINCT cfg_group FROM lmn_sys_config
			WHERE cfg_group IS NOT NULL AND cfg_group <> ''
			ORDER BY cfg_group
			""".trimIndent(),
		) { rs, _ -> rs.getString(1) }

	/** 按 group+key 找主键（含已停用行），供内部固定键幂等写入。 */
	fun findAnyId(group: String, key: String): Long? =
		jdbc.query(
			"SELECT id FROM lmn_sys_config WHERE cfg_group = ? AND cfg_key = ? LIMIT 1",
			{ rs, _ -> rs.getLong(1) },
			group,
			key,
		).firstOrNull()

	fun exists(group: String, key: String, excludeId: Long? = null): Boolean {
		return if (excludeId == null) {
			jdbc.query(
				"SELECT 1 FROM lmn_sys_config WHERE cfg_group = ? AND cfg_key = ?",
				{ _, _ -> 1 },
				group,
				key,
			).isNotEmpty()
		} else {
			jdbc.query(
				"SELECT 1 FROM lmn_sys_config WHERE cfg_group = ? AND cfg_key = ? AND id <> ?",
				{ _, _ -> 1 },
				group,
				key,
				excludeId,
			).isNotEmpty()
		}
	}

	fun insert(
		enabled: Int,
		group: String,
		key: String,
		value: String?,
		name: String,
		remark: String?,
		sortNo: Int,
		at: Instant,
		by: String,
		byName: String,
	): Long {
		val kh = GeneratedKeyHolder()
		jdbc.update({ conn ->
			val ps = conn.prepareStatement(
				"""
				INSERT INTO lmn_sys_config (
					enabled, cfg_group, cfg_key, cfg_value,
					name, remark, sort_no, create_time, create_by, create_name
				) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
				""".trimIndent(),
				Statement.RETURN_GENERATED_KEYS,
			)
			ps.setInt(1, enabled)
			ps.setString(2, group)
			ps.setString(3, key)
			ps.setString(4, value)
			ps.setString(5, name)
			ps.setString(6, remark)
			ps.setInt(7, sortNo)
			ps.setTimestamp(8, Timestamp.from(at))
			ps.setString(9, by)
			ps.setString(10, byName)
			ps
		}, kh)
		return kh.key?.toLong() ?: 0L
	}

	fun deleteById(id: Long): Int =
		jdbc.update("DELETE FROM lmn_sys_config WHERE id = ?", id)

	fun updateValue(
		id: Long,
		value: String?,
		enabled: Int,
		name: String,
		remark: String?,
		sortNo: Int,
		at: Instant,
		by: String,
		byName: String,
	): Int =
		jdbc.update(
			"""
			UPDATE lmn_sys_config
			SET cfg_value = ?, enabled = ?, name = ?, remark = ?, sort_no = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			value,
			enabled,
			name,
			remark,
			sortNo,
			Timestamp.from(at),
			by,
			byName,
			id,
		)

	private fun mapRow(rs: java.sql.ResultSet) = ConfigRow(
		id = rs.getLong("id"),
		enabled = rs.getInt("enabled"),
		cfgGroup = rs.getString("cfg_group"),
		cfgKey = rs.getString("cfg_key"),
		cfgValue = rs.getString("cfg_value"),
		name = rs.getString("name"),
		remark = rs.getString("remark"),
		sortNo = rs.getInt("sort_no"),
		createTime = rs.getTimestamp("create_time")?.toInstant(),
		createName = rs.getString("create_name"),
		updateTime = rs.getTimestamp("update_time")?.toInstant(),
		updateName = rs.getString("update_name"),
	)
}
