package com.ljq.nursing.modules.metadata.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.audit.AuditTimes
import com.ljq.nursing.common.db.SqlPaging
import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

@Repository
class MetadataJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class MetadataRow(
		val id: Long,
		val enabled: Int,
		val category: String,
		val code: String,
		val name: String,
		val unit: String?,
		val sortOrder: Int,
		val reserved1: String?,
		val reserved2: String?,
		val remark: String?,
		val createTime: Instant?,
		val createBy: String?,
		val createName: String?,
		val updateTime: Instant?,
		val updateBy: String?,
		val updateName: String?,
	)

	fun findAll(category: String? = null, offset: Int? = null, limit: Int? = null): List<MetadataRow> {
		val cat = category?.trim()?.ifBlank { null }
		val sql = StringBuilder(
			"""
			SELECT id, enabled, category, code, name, unit, sort_order,
				reserved1, reserved2, remark,
				create_time, create_by, create_name, update_time, update_by, update_name
			FROM lmn_sys_metadata
			WHERE 1 = 1
			""".trimIndent(),
		)
		val args = mutableListOf<Any>()
		if (cat != null) {
			sql.append(" AND category = ?")
			args.add(cat)
		}
		sql.append(" ORDER BY category, sort_order, id")
		if (offset != null && limit != null) {
			sql.append(SqlPaging.limitClause(offset, limit))
		}
		return jdbc.query(sql.toString(), { rs, _ -> mapRow(rs) }, *args.toTypedArray())
	}

	fun countAll(category: String? = null): Long {
		val cat = category?.trim()?.ifBlank { null }
		return if (cat == null) {
			jdbc.queryForObject("SELECT COUNT(1) FROM lmn_sys_metadata", Long::class.javaObjectType) ?: 0L
		} else {
			jdbc.queryForObject(
				"SELECT COUNT(1) FROM lmn_sys_metadata WHERE category = ?",
				Long::class.javaObjectType,
				cat,
			) ?: 0L
		}
	}

	/** 已出现过的类别编码（去重）。 */
	fun findDistinctCategories(): List<String> {
		val sql = """
			SELECT DISTINCT category
			FROM lmn_sys_metadata
			WHERE category IS NOT NULL AND category <> ''
			ORDER BY category
		""".trimIndent()
		return jdbc.query(sql) { rs, _ -> rs.getString("category") ?: "" }.filter { it.isNotBlank() }
	}

	fun findEnabled(category: String?): List<MetadataRow> {
		val sql = if (category.isNullOrBlank()) {
			"""
			SELECT id, enabled, category, code, name, unit, sort_order,
				reserved1, reserved2, remark,
				create_time, create_by, create_name, update_time, update_by, update_name
			FROM lmn_sys_metadata
			WHERE enabled = 1
			ORDER BY category, sort_order, id
			""".trimIndent()
		} else {
			"""
			SELECT id, enabled, category, code, name, unit, sort_order,
				reserved1, reserved2, remark,
				create_time, create_by, create_name, update_time, update_by, update_name
			FROM lmn_sys_metadata
			WHERE enabled = 1 AND category = ?
			ORDER BY sort_order, id
			""".trimIndent()
		}
		return if (category.isNullOrBlank()) {
			jdbc.query(sql) { rs, _ -> mapRow(rs) }
		} else {
			jdbc.query(sql, { rs, _ -> mapRow(rs) }, category.trim())
		}
	}

	fun findById(id: Long): MetadataRow? {
		val sql = """
			SELECT id, enabled, category, code, name, unit, sort_order,
				reserved1, reserved2, remark,
				create_time, create_by, create_name, update_time, update_by, update_name
			FROM lmn_sys_metadata
			WHERE id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRow(rs) }, id).firstOrNull()
	}

	/** 类别 + 码（忽略大小写/首尾空白）；含停用。 */
	fun findByCategoryAndCode(category: String, code: String): MetadataRow? {
		val cat = category.trim()
		val key = code.trim()
		if (cat.isEmpty() || key.isEmpty()) return null
		val sql = """
			SELECT id, enabled, category, code, name, unit, sort_order,
				reserved1, reserved2, remark,
				create_time, create_by, create_name, update_time, update_by, update_name
			FROM lmn_sys_metadata
			WHERE category = ? AND UPPER(TRIM(code)) = UPPER(?)
			LIMIT 1
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRow(rs) }, cat, key).firstOrNull()
	}

	/** 类别 + 码**精确**匹配（大小写敏感，仅去首尾空白）；含停用。 */
	fun findByCategoryAndCodeExact(category: String, code: String): MetadataRow? {
		val cat = category.trim()
		val key = code.trim()
		if (cat.isEmpty() || key.isEmpty()) return null
		val sql = """
			SELECT id, enabled, category, code, name, unit, sort_order,
				reserved1, reserved2, remark,
				create_time, create_by, create_name, update_time, update_by, update_name
			FROM lmn_sys_metadata
			WHERE category = ? AND code COLLATE utf8mb4_bin = ?
			LIMIT 1
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRow(rs) }, cat, key).firstOrNull()
	}

	fun existsByCategoryAndCode(category: String, code: String, excludeId: Long? = null): Boolean {
		return if (excludeId == null) {
			jdbc.query(
				"SELECT 1 FROM lmn_sys_metadata WHERE category = ? AND code = ?",
				{ _, _ -> 1 },
				category,
				code,
			).isNotEmpty()
		} else {
			jdbc.query(
				"SELECT 1 FROM lmn_sys_metadata WHERE category = ? AND code = ? AND id <> ?",
				{ _, _ -> 1 },
				category,
				code,
				excludeId,
			).isNotEmpty()
		}
	}

	fun insert(
		enabled: Int,
		category: String,
		code: String,
		name: String,
		unit: String?,
		sortOrder: Int,
		reserved1: String?,
		reserved2: String?,
		remark: String?,
		actor: AuditActor,
	): Long {
		val sql = """
			INSERT INTO lmn_sys_metadata (
				enabled, category, code, name, unit, sort_order,
				reserved1, reserved2, remark,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
		""".trimIndent()
		return jdbc.insertWithIdentity(sql) { ps ->
			ps.setInt(1, enabled)
			ps.setString(2, category)
			ps.setString(3, code)
			ps.setString(4, name)
			ps.setString(5, unit)
			ps.setInt(6, sortOrder)
			ps.setString(7, reserved1)
			ps.setString(8, reserved2)
			ps.setString(9, remark)
			ps.setTimestamp(10, Timestamp.from(actor.at))
			ps.setString(11, actor.empNo)
			ps.setString(12, actor.name)
		}
	}

	fun update(
		id: Long,
		enabled: Int,
		category: String,
		code: String,
		name: String,
		unit: String?,
		sortOrder: Int,
		reserved1: String?,
		reserved2: String?,
		remark: String?,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_sys_metadata
			SET enabled = ?, category = ?, code = ?, name = ?, unit = ?, sort_order = ?,
				reserved1 = ?, reserved2 = ?, remark = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			enabled,
			category,
			code,
			name,
			unit,
			sortOrder,
			reserved1,
			reserved2,
			remark,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun updateStatus(id: Long, enabled: Int, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_sys_metadata SET enabled = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			enabled,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun delete(id: Long) {
		jdbc.update("DELETE FROM lmn_sys_metadata WHERE id = ?", id)
	}

	private fun mapRow(rs: ResultSet): MetadataRow {
		val unit = try {
			rs.getString("unit")
		} catch (_: Exception) {
			null
		}
		return MetadataRow(
			id = rs.getLong("id"),
			enabled = rs.getInt("enabled"),
			category = rs.getString("category") ?: "",
			code = rs.getString("code") ?: "",
			name = rs.getString("name") ?: "",
			unit = unit,
			sortOrder = rs.getInt("sort_order"),
			reserved1 = rs.getString("reserved1"),
			reserved2 = rs.getString("reserved2"),
			remark = rs.getString("remark"),
			createTime = AuditTimes.read(rs, rs.findColumn("create_time")),
			createBy = rs.getString("create_by"),
			createName = rs.getString("create_name"),
			updateTime = AuditTimes.read(rs, rs.findColumn("update_time")),
			updateBy = rs.getString("update_by"),
			updateName = rs.getString("update_name"),
		)
	}
}
