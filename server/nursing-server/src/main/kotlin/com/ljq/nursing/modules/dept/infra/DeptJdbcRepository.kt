package com.ljq.nursing.modules.dept.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.audit.AuditTimes
import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.dao.DataAccessException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.SQLException
import java.sql.Timestamp
import java.time.Instant

/** 科室表 lmn_sys_dept。 */
@Repository
class DeptJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class DeptRow(
		val id: Long,
		val code: String,
		val hisCode: String?,
		val name: String,
		val type: String,
		val parentId: Long?,
		val enabled: Int,
		val sortOrder: Int,
		val remark: String?,
		val createTime: Instant?,
		val createBy: String?,
		val createName: String?,
		val updateTime: Instant?,
		val updateBy: String?,
		val updateName: String?,
		/** LOCAL 手工 / HIS 同步 */
		val source: String = "LOCAL",
	)

	data class HisUpsert(
		val code: String,
		val hisCode: String,
		val name: String,
		val type: String,
		val parentId: Long?,
		val enabled: Int,
		val sortOrder: Int,
	)

	fun findAll(): List<DeptRow> {
		val sql = """
			SELECT id, code, his_code, name, type, parent_id, enabled, sort_order, remark,
				create_time, create_by, create_name, update_time, update_by, update_name,
				source
			FROM lmn_sys_dept
			ORDER BY sort_order, id
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapDept(rs) })
	}

	fun findEnabled(): List<DeptRow> {
		val sql = """
			SELECT id, code, his_code, name, type, parent_id, enabled, sort_order, remark,
				create_time, create_by, create_name, update_time, update_by, update_name,
				source
			FROM lmn_sys_dept
			WHERE enabled = 1
			ORDER BY sort_order, id
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapDept(rs) })
	}

	fun findById(id: Long): DeptRow? {
		val sql = """
			SELECT id, code, his_code, name, type, parent_id, enabled, sort_order, remark,
				create_time, create_by, create_name, update_time, update_by, update_name,
				source
			FROM lmn_sys_dept
			WHERE id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapDept(rs) }, id).firstOrNull()
	}

	fun findByCode(code: String): DeptRow? {
		val sql = """
			SELECT id, code, his_code, name, type, parent_id, enabled, sort_order, remark,
				create_time, create_by, create_name, update_time, update_by, update_name,
				source
			FROM lmn_sys_dept
			WHERE code = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapDept(rs) }, code).firstOrNull()
	}

	fun findByHisCode(hisCode: String): DeptRow? {
		val sql = """
			SELECT id, code, his_code, name, type, parent_id, enabled, sort_order, remark,
				create_time, create_by, create_name, update_time, update_by, update_name,
				source
			FROM lmn_sys_dept
			WHERE his_code = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapDept(rs) }, hisCode).firstOrNull()
	}

	/** HIS 主数据批量预查：同时匹配内部 code 与 his_code，避免逐行回查。 */
	fun findBySyncCodes(codes: Collection<String>): List<DeptRow> {
		val keys = codes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (keys.isEmpty()) return emptyList()
		val placeholders = keys.joinToString(",") { "?" }
		val sql = """
			SELECT id, code, his_code, name, type, parent_id, enabled, sort_order, remark,
				create_time, create_by, create_name, update_time, update_by, update_name,
				source
			FROM lmn_sys_dept
			WHERE code IN ($placeholders) OR his_code IN ($placeholders)
			ORDER BY id ASC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapDept(rs) }, *(keys + keys).toTypedArray())
	}

	fun existsByCode(code: String): Boolean {
		return jdbc.query(
			"SELECT 1 FROM lmn_sys_dept WHERE code = ?",
			{ _, _ -> 1 },
			code,
		).isNotEmpty()
	}

	fun existsByHisCode(hisCode: String, excludeId: Long?): Boolean {
		val sql = if (excludeId == null) {
			"SELECT 1 FROM lmn_sys_dept WHERE his_code = ?"
		} else {
			"SELECT 1 FROM lmn_sys_dept WHERE his_code = ? AND id <> ?"
		}
		return if (excludeId == null) {
			jdbc.query(sql, { _, _ -> 1 }, hisCode).isNotEmpty()
		} else {
			jdbc.query(sql, { _, _ -> 1 }, hisCode, excludeId).isNotEmpty()
		}
	}

	fun findParentId(id: Long): Long? {
		return jdbc.query(
			"SELECT parent_id FROM lmn_sys_dept WHERE id = ?",
			{ rs, _ -> rs.getObject(1) as Long? },
			id,
		).firstOrNull()
	}

	fun insert(
		code: String,
		hisCode: String?,
		name: String,
		type: String,
		parentId: Long?,
		sortOrder: Int,
		remark: String?,
		actor: AuditActor,
	): Long {
		val sql = """
			INSERT INTO lmn_sys_dept (
				code, his_code, name, type, parent_id, enabled, sort_order, remark, source,
				create_time, create_by, create_name
			)
			VALUES (?, ?, ?, ?, ?, 1, ?, ?, 'LOCAL', ?, ?, ?)
		""".trimIndent()
		return jdbc.insertWithIdentity(sql) { ps ->
			ps.setString(1, code)
			ps.setString(2, hisCode)
			ps.setString(3, name)
			ps.setString(4, type)
			ps.setObject(5, parentId)
			ps.setInt(6, sortOrder)
			ps.setString(7, remark)
			ps.setTimestamp(8, Timestamp.from(actor.at))
			ps.setString(9, actor.empNo)
			ps.setString(10, actor.name)
		}
	}

	fun insertHis(
		code: String,
		hisCode: String,
		name: String,
		type: String,
		parentId: Long?,
		enabled: Int,
		sortOrder: Int,
		actor: AuditActor,
	): Long {
		val sql = """
			INSERT INTO lmn_sys_dept (
				code, his_code, name, type, parent_id, enabled, sort_order, remark, source,
				create_time, create_by, create_name
			)
			VALUES (?, ?, ?, ?, ?, ?, ?, NULL, 'HIS', ?, ?, ?)
		""".trimIndent()
		return jdbc.insertWithIdentity(sql) { ps ->
			ps.setString(1, code)
			ps.setString(2, hisCode)
			ps.setString(3, name)
			ps.setString(4, type)
			ps.setObject(5, parentId)
			ps.setInt(6, enabled)
			ps.setInt(7, sortOrder)
			ps.setTimestamp(8, Timestamp.from(actor.at))
			ps.setString(9, actor.empNo)
			ps.setString(10, actor.name)
		}
	}

	fun updateHis(
		id: Long,
		hisCode: String,
		name: String,
		type: String,
		parentId: Long?,
		enabled: Int,
		sortOrder: Int,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_sys_dept
			SET his_code = ?, name = ?, type = ?, parent_id = ?, enabled = ?, sort_order = ?, source = 'HIS',
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			hisCode,
			name,
			type,
			parentId,
			enabled,
			sortOrder,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	/** HIS 科室/病区批量 upsert；唯一键冲突时保留内部 code，仅更新 HIS 可变字段。 */
	fun upsertHis(rows: Collection<HisUpsert>, actor: AuditActor) {
		if (rows.isEmpty()) return
		val sql = """
			INSERT INTO lmn_sys_dept (
				code, his_code, name, type, parent_id, enabled, sort_order, remark, source,
				create_time, create_by, create_name
			)
			VALUES (?, ?, ?, ?, ?, ?, ?, NULL, 'HIS', ?, ?, ?)
			ON DUPLICATE KEY UPDATE
				his_code = VALUES(his_code), name = VALUES(name), type = VALUES(type),
				parent_id = VALUES(parent_id), enabled = VALUES(enabled), sort_order = VALUES(sort_order),
				source = 'HIS', update_time = VALUES(create_time),
				update_by = VALUES(create_by), update_name = VALUES(create_name)
		""".trimIndent()
		val timestamp = Timestamp.from(actor.at)
		val args = rows.map { row ->
			arrayOf<Any?>(
				row.code, row.hisCode, row.name, row.type, row.parentId, row.enabled, row.sortOrder,
				timestamp, actor.empNo, actor.name,
			)
		}
		jdbc.batchUpdate(sql, args)
	}

	/** FULL 同步：停用本次未出现的 HIS 来源科室/病区 */
	fun disableHisMissing(type: String, keepHisCodes: Collection<String>, actor: AuditActor): Int {
		if (keepHisCodes.isEmpty()) return 0
		val ph = keepHisCodes.joinToString(",") { "?" }
		val args = mutableListOf<Any>(Timestamp.from(actor.at), actor.empNo, actor.name, type)
		args.addAll(keepHisCodes)
		return jdbc.update(
			"""
			UPDATE lmn_sys_dept
			SET enabled = 0, update_time = ?, update_by = ?, update_name = ?
			WHERE source = 'HIS' AND type = ? AND enabled = 1
				AND (his_code IS NULL OR his_code NOT IN ($ph))
			""".trimIndent(),
			*args.toTypedArray(),
		)
	}

	fun update(
		id: Long,
		hisCode: String?,
		name: String,
		parentId: Long?,
		sortOrder: Int,
		remark: String?,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_sys_dept
			SET his_code = ?, name = ?, parent_id = ?, sort_order = ?, remark = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			hisCode,
			name,
			parentId,
			sortOrder,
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
			UPDATE lmn_sys_dept SET enabled = ?, update_time = ?, update_by = ?, update_name = ?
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
		jdbc.update("DELETE FROM lmn_sys_dept WHERE id = ?", id)
	}

	fun countChildren(deptId: Long): Long {
		return jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_sys_dept WHERE parent_id = ?",
			Long::class.javaObjectType,
			deptId,
		) ?: 0
	}

	/** 科室 → 默认科室设为它的账号数 */
	fun userCounts(): Map<Long, Long> {
		val sql = """
			SELECT default_dept_id, COUNT(1)
			FROM lmn_sys_user
			WHERE default_dept_id IS NOT NULL
			GROUP BY default_dept_id
		""".trimIndent()
		val map = LinkedHashMap<Long, Long>()
		jdbc.query(sql) { rs -> map[rs.getLong(1)] = rs.getLong(2) }
		return map
	}

	/** 数据范围引用了该科室 code 的行数（lmn_sys_user_scope） */
	fun countScopeRefs(code: String): Long {
		return jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_sys_user_scope WHERE scope_code = ?",
			Long::class.javaObjectType,
			code,
		) ?: 0
	}

	/**
	 * 业务软引用：WARD 查 ward_code；DEPT 查 dept_code。
	 * 表不存在时计 0（种子库尚未建齐时可删主数据）。
	 */
	fun countBusinessRefs(type: String, codes: Collection<String>): Long {
		val keys = codes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (keys.isEmpty()) return 0
		val ph = keys.joinToString(",") { "?" }
		val args = keys.toTypedArray()
		var total = 0L
		if (type.equals("WARD", ignoreCase = true)) {
			total += countQuiet("SELECT COUNT(1) FROM lmn_visit WHERE ward_code IN ($ph)", args)
			total += countQuiet("SELECT COUNT(1) FROM lmn_hand_shift WHERE ward_code IN ($ph)", args)
			total += countQuiet("SELECT COUNT(1) FROM lmn_med_team WHERE ward_code IN ($ph)", args)
			total += countQuiet(
				"SELECT COUNT(1) FROM lmn_hand_shift_tpl WHERE scope = 'WARD' AND ward_code IN ($ph)",
				args,
			)
		} else {
			total += countQuiet("SELECT COUNT(1) FROM lmn_visit WHERE dept_code IN ($ph)", args)
		}
		return total
	}

	private fun countQuiet(sql: String, args: Array<String>): Long {
		return try {
			jdbc.queryForObject(sql, Long::class.javaObjectType, *args) ?: 0
		} catch (ex: DataAccessException) {
			if (hasMissingTableSqlState(ex)) 0 else throw ex
		}
	}

	/** 仅 MySQL/OceanBase 的 42S02 表示表不存在；其他数据库异常必须阻断删除。 */
	private fun hasMissingTableSqlState(ex: Throwable): Boolean {
		var cause: Throwable? = ex
		while (cause != null) {
			if (cause is SQLException && cause.sqlState == MISSING_TABLE_SQL_STATE) return true
			cause = cause.cause
		}
		return false
	}

	private fun mapDept(rs: ResultSet): DeptRow {
		return DeptRow(
			id = rs.getLong(1),
			code = rs.getString(2),
			hisCode = rs.getString(3),
			name = rs.getString(4),
			type = rs.getString(5),
			parentId = rs.getObject(6) as Long?,
			enabled = rs.getInt(7),
			sortOrder = rs.getInt(8),
			remark = rs.getString(9),
			createTime = AuditTimes.read(rs, 10),
			createBy = rs.getString(11),
			createName = rs.getString(12),
			updateTime = AuditTimes.read(rs, 13),
			updateBy = rs.getString(14),
			updateName = rs.getString(15),
			source = rs.getString("source") ?: "LOCAL",
		)
	}

	private companion object {
		const val MISSING_TABLE_SQL_STATE = "42S02"
	}
}
