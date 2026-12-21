package com.ljq.nursing.modules.user.infra.account

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.audit.AuditTimes
import com.ljq.nursing.common.db.SqlPaging
import com.ljq.nursing.modules.user.infra.UserJdbcRepository
import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

/** 账号查询与本地账号维护。 */
@Repository
class UserAccountJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	fun findAll(
		deptId: Long? = null,
		wardId: Long? = null,
		name: String? = null,
		accountRealm: String? = null,
		/** 操作人可管科室/病区 id；null=不限制；empty=无人可见 */
		manageableDeptIds: Set<Long>? = null,
		/** true=仅无 WARD 范围关联的账号 */
		noWardScope: Boolean = false,
		roleId: Long? = null,
		offset: Int? = null,
		limit: Int? = null,
	): List<UserJdbcRepository.UserRow> {
		val (where, args) = buildListFilter(deptId, wardId, name, accountRealm, manageableDeptIds, noWardScope, roleId)
		val sql = StringBuilder(
			"""
			SELECT u.id, u.emp_no, u.name, u.status, u.reserved, u.account_realm,
				u.default_dept_id, d.name, u.last_login_time,
				u.create_time, u.create_name, u.update_time, u.update_name,
				u.source
			FROM lmn_sys_user u
			LEFT JOIN lmn_sys_dept d ON d.id = u.default_dept_id
			WHERE 1 = 1
			""".trimIndent(),
		)
		sql.append(where)
		sql.append(" ORDER BY u.id")
		if (offset != null && limit != null) {
			sql.append(SqlPaging.limitClause(offset, limit))
		}
		return jdbc.query(sql.toString(), { rs, _ -> mapUser(rs) }, *args.toTypedArray())
	}

	fun countAll(
		deptId: Long? = null,
		wardId: Long? = null,
		name: String? = null,
		accountRealm: String? = null,
		manageableDeptIds: Set<Long>? = null,
		noWardScope: Boolean = false,
		roleId: Long? = null,
	): Long {
		val (where, args) = buildListFilter(deptId, wardId, name, accountRealm, manageableDeptIds, noWardScope, roleId)
		val sql = """
			SELECT COUNT(1)
			FROM lmn_sys_user u
			WHERE 1 = 1
			$where
		""".trimIndent()
		return jdbc.queryForObject(sql, Long::class.javaObjectType, *args.toTypedArray()) ?: 0L
	}

	private fun buildListFilter(
		deptId: Long?,
		wardId: Long?,
		name: String?,
		accountRealm: String?,
		manageableDeptIds: Set<Long>?,
		noWardScope: Boolean,
		roleId: Long?,
	): Pair<String, MutableList<Any>> {
		val sql = StringBuilder()
		val args = mutableListOf<Any>()
		if (!accountRealm.isNullOrBlank()) {
			sql.append(" AND u.account_realm = ?")
			args.add(accountRealm.trim().uppercase())
		}
		if (manageableDeptIds != null) {
			if (manageableDeptIds.isEmpty()) {
				sql.append(" AND 1 = 0")
			} else {
				val placeholders = manageableDeptIds.joinToString(",") { "?" }
				sql.append(
					"""
					 AND (
						u.default_dept_id IN ($placeholders)
						OR EXISTS (
							SELECT 1 FROM lmn_sys_user_scope s
							INNER JOIN lmn_sys_dept sd ON sd.code = s.scope_code
							WHERE s.user_id = u.id AND sd.id IN ($placeholders)
						)
					)
					""".trimIndent(),
				)
				args.addAll(manageableDeptIds)
				args.addAll(manageableDeptIds)
			}
		}
		if (noWardScope) {
			sql.append(
				"""
				 AND NOT EXISTS (
					SELECT 1 FROM lmn_sys_user_scope s
					WHERE s.user_id = u.id AND s.scope_type = 'WARD'
				)
				""".trimIndent(),
			)
		} else if (wardId != null) {
			sql.append(
				"""
				 AND (
					u.default_dept_id = ?
					OR EXISTS (
						SELECT 1 FROM lmn_sys_user_scope s
						INNER JOIN lmn_sys_dept sd ON sd.code = s.scope_code
						WHERE s.user_id = u.id AND sd.id = ?
					)
				)
				""".trimIndent(),
			)
			args.add(wardId)
			args.add(wardId)
		} else if (deptId != null) {
			sql.append(
				"""
				 AND (
					u.default_dept_id = ?
					OR u.default_dept_id IN (SELECT id FROM lmn_sys_dept WHERE parent_id = ?)
					OR EXISTS (
						SELECT 1 FROM lmn_sys_user_scope s
						INNER JOIN lmn_sys_dept sd ON sd.code = s.scope_code
						WHERE s.user_id = u.id AND (sd.id = ? OR sd.parent_id = ?)
					)
				)
				""".trimIndent(),
			)
			args.add(deptId)
			args.add(deptId)
			args.add(deptId)
			args.add(deptId)
		}
		val nameKw = name?.trim().orEmpty()
		if (nameKw.isNotEmpty()) {
			sql.append(" AND (u.name LIKE ? OR u.emp_no LIKE ?)")
			args.add("%$nameKw%")
			args.add("%$nameKw%")
		}
		if (roleId != null) {
			sql.append(
				"""
				 AND EXISTS (
					SELECT 1 FROM lmn_sys_user_role ur
					WHERE ur.user_id = u.id AND ur.role_id = ?
				)
				""".trimIndent(),
			)
			args.add(roleId)
		}
		return sql.toString() to args
	}

	/** 目标账号是否落在可管科室/病区集合内 */
	fun userIntersectsDeptIds(userId: Long, deptIds: Set<Long>): Boolean {
		if (deptIds.isEmpty()) return false
		val placeholders = deptIds.joinToString(",") { "?" }
		val sql = """
			SELECT 1 FROM lmn_sys_user u
			WHERE u.id = ?
			  AND (
				u.default_dept_id IN ($placeholders)
				OR EXISTS (
					SELECT 1 FROM lmn_sys_user_scope s
					INNER JOIN lmn_sys_dept sd ON sd.code = s.scope_code
					WHERE s.user_id = u.id AND sd.id IN ($placeholders)
				)
			  )
		""".trimIndent()
		val args = mutableListOf<Any>(userId)
		args.addAll(deptIds)
		args.addAll(deptIds)
		return jdbc.query(sql, { _, _ -> 1 }, *args.toTypedArray()).isNotEmpty()
	}

	/** 下拉用：只查启用账号；默认仅护理归属（临床指派）。 */
	fun findEnabled(accountRealm: String? = "CLINICAL"): List<UserJdbcRepository.UserRow> {
		val sql = StringBuilder(
			"""
			SELECT u.id, u.emp_no, u.name, u.status, u.reserved, u.account_realm,
				u.default_dept_id, d.name, u.last_login_time,
				u.create_time, u.create_name, u.update_time, u.update_name,
				u.source
			FROM lmn_sys_user u
			LEFT JOIN lmn_sys_dept d ON d.id = u.default_dept_id
			WHERE u.status = 1
			""".trimIndent(),
		)
		val args = mutableListOf<Any>()
		if (!accountRealm.isNullOrBlank()) {
			sql.append(" AND u.account_realm = ?")
			args.add(accountRealm.trim().uppercase())
		}
		sql.append(" ORDER BY u.id")
		return jdbc.query(sql.toString(), { rs, _ -> mapUser(rs) }, *args.toTypedArray())
	}

	/**
	 * 下拉：启用且属于指定病区的账号（护理归属）。
	 * 口径：默认科室=该病区，或明确挂了该病区的 WARD 范围。
	 * 不含「仅挂上级科室 DEPT」的账号（否则同科室其它病区同名职工会混进本病区）。
	 * 不含 reserved 超管。
	 */
	fun findEnabledByWardCode(wardCode: String): List<UserJdbcRepository.UserRow> {
		val code = wardCode.trim()
		if (code.isEmpty()) return emptyList()
		val sql = """
			SELECT DISTINCT u.id, u.emp_no, u.name, u.status, u.reserved, u.account_realm,
				u.default_dept_id, d.name, u.last_login_time,
				u.create_time, u.create_name, u.update_time, u.update_name,
				u.source
			FROM lmn_sys_user u
			LEFT JOIN lmn_sys_dept d ON d.id = u.default_dept_id
			WHERE u.status = 1
			  AND u.reserved = 0
			  AND u.account_realm = 'CLINICAL'
			  AND (
				UPPER(TRIM(d.code)) = UPPER(?)
				OR EXISTS (
					SELECT 1 FROM lmn_sys_user_scope s
					WHERE s.user_id = u.id
					  AND s.scope_type = 'WARD'
					  AND UPPER(TRIM(s.scope_code)) = UPPER(?)
				)
			  )
			ORDER BY u.id
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapUser(rs) }, code, code)
	}

	/** 启用账号是否属于指定病区（与 [findEnabledByWardCode] 同口径）。 */
	fun empIntersectsWardCode(empNo: String, wardCode: String): Boolean {
		val emp = empNo.trim()
		val code = wardCode.trim()
		if (emp.isEmpty() || code.isEmpty()) return false
		val sql = """
			SELECT 1 FROM lmn_sys_user u
			LEFT JOIN lmn_sys_dept d ON d.id = u.default_dept_id
			WHERE u.status = 1
			  AND u.reserved = 0
			  AND u.account_realm = 'CLINICAL'
			  AND UPPER(TRIM(u.emp_no)) = UPPER(?)
			  AND (
				UPPER(TRIM(d.code)) = UPPER(?)
				OR EXISTS (
					SELECT 1 FROM lmn_sys_user_scope s
					WHERE s.user_id = u.id
					  AND s.scope_type = 'WARD'
					  AND UPPER(TRIM(s.scope_code)) = UPPER(?)
				)
			  )
		""".trimIndent()
		return jdbc.query(sql, { _, _ -> 1 }, emp, code, code).isNotEmpty()
	}

	fun findById(id: Long): UserJdbcRepository.UserRow? {
		val sql = """
			SELECT u.id, u.emp_no, u.name, u.status, u.reserved, u.account_realm,
				u.default_dept_id, d.name, u.last_login_time,
				u.create_time, u.create_name, u.update_time, u.update_name,
				u.source
			FROM lmn_sys_user u
			LEFT JOIN lmn_sys_dept d ON d.id = u.default_dept_id
			WHERE u.id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapUser(rs) }, id).firstOrNull()
	}

	/** 批量按 id 查用户；空入参直接空表，避免非法 IN ()。 */
	fun findByIds(ids: Collection<Long>): List<UserJdbcRepository.UserRow> {
		val distinct = ids.distinct()
		if (distinct.isEmpty()) return emptyList()
		val placeholders = distinct.joinToString(",") { "?" }
		val sql = """
			SELECT u.id, u.emp_no, u.name, u.status, u.reserved, u.account_realm,
				u.default_dept_id, d.name, u.last_login_time,
				u.create_time, u.create_name, u.update_time, u.update_name,
				u.source
			FROM lmn_sys_user u
			LEFT JOIN lmn_sys_dept d ON d.id = u.default_dept_id
			WHERE u.id IN ($placeholders)
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapUser(rs) }, *distinct.toTypedArray())
	}

	fun findByEmpNo(empNo: String): UserJdbcRepository.UserRow? {
		val sql = """
			SELECT u.id, u.emp_no, u.name, u.status, u.reserved, u.account_realm,
				u.default_dept_id, d.name, u.last_login_time,
				u.create_time, u.create_name, u.update_time, u.update_name,
				u.source
			FROM lmn_sys_user u
			LEFT JOIN lmn_sys_dept d ON d.id = u.default_dept_id
			WHERE u.emp_no = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapUser(rs) }, empNo).firstOrNull()
	}

	/** HIS 职工批量预查；空入参不执行 SQL。 */
	fun findByEmpNos(empNos: Collection<String>): List<UserJdbcRepository.UserRow> {
		val keys = empNos.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (keys.isEmpty()) return emptyList()
		val placeholders = keys.joinToString(",") { "?" }
		val sql = """
			SELECT u.id, u.emp_no, u.name, u.status, u.reserved, u.account_realm,
				u.default_dept_id, d.name, u.last_login_time,
				u.create_time, u.create_name, u.update_time, u.update_name,
				u.source
			FROM lmn_sys_user u
			LEFT JOIN lmn_sys_dept d ON d.id = u.default_dept_id
			WHERE u.emp_no IN ($placeholders)
			ORDER BY u.id ASC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapUser(rs) }, *keys.toTypedArray())
	}

	fun existsByEmpNo(empNo: String): Boolean {
		return jdbc.query(
			"SELECT 1 FROM lmn_sys_user WHERE emp_no = ?",
			{ _, _ -> 1 },
			empNo,
		).isNotEmpty()
	}

	fun insert(
		empNo: String,
		name: String,
		passwordHash: String,
		accountRealm: String,
		defaultDeptId: Long?,
		createdAt: Instant,
		createdBy: String,
		createdByName: String,
	): Long {
		val sql = """
			INSERT INTO lmn_sys_user (emp_no, name, password_hash, status, reserved, account_realm, default_dept_id, source,
				create_time, create_by, create_name)
			VALUES (?, ?, ?, 1, 0, ?, ?, 'LOCAL', ?, ?, ?)
		""".trimIndent()
		return jdbc.insertWithIdentity(sql) { ps ->
			ps.setString(1, empNo)
			ps.setString(2, name)
			ps.setString(3, passwordHash)
			ps.setString(4, accountRealm)
			ps.setObject(5, defaultDeptId)
			ps.setTimestamp(6, Timestamp.from(createdAt))
			ps.setString(7, createdBy)
			ps.setString(8, createdByName)
		}
	}

	fun updateStatus(id: Long, status: Int, at: Instant, by: String, byName: String) {
		jdbc.update(
			"""
			UPDATE lmn_sys_user
			SET status = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			status,
			Timestamp.from(at),
			by,
			byName,
			id,
		)
	}

	fun updateProfile(id: Long, name: String, defaultDeptId: Long?, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_sys_user
			SET name = ?, default_dept_id = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			name,
			defaultDeptId,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun touchUpdated(id: Long, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_sys_user
			SET update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun updatePasswordHash(userId: Long, passwordHash: String, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_sys_user
			SET password_hash = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			passwordHash,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			userId,
		)
	}

	private fun mapUser(rs: ResultSet): UserJdbcRepository.UserRow {
		return UserJdbcRepository.UserRow(
			id = rs.getLong(1),
			empNo = rs.getString(2),
			name = rs.getString(3),
			status = rs.getInt(4),
			reserved = rs.getInt(5),
			accountRealm = rs.getString(6)?.trim()?.uppercase().orEmpty().ifBlank { "CLINICAL" },
			defaultDeptId = rs.getObject(7) as Long?,
			defaultDeptName = rs.getString(8),
			lastLoginTime = AuditTimes.read(rs, 9),
			createTime = AuditTimes.read(rs, 10),
			createName = rs.getString(11),
			updateTime = AuditTimes.read(rs, 12),
			updateName = rs.getString(13),
			source = rs.getString("source") ?: "LOCAL",
		)
	}
}
