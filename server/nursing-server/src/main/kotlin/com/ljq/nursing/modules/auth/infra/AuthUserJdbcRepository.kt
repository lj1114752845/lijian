package com.ljq.nursing.modules.auth.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.auth.domain.AuthUser
import com.ljq.nursing.modules.auth.domain.UserScope
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp

/**
 * 登录相关查库。JdbcTemplate 就是手写 SQL，没有 JPA 实体映射。
 */
@Repository
class AuthUserJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	fun findByEmpNo(empNo: String): AuthUser? {
		val sql = """
			SELECT u.id, u.emp_no, u.name, u.password_hash, u.status, u.reserved,
				u.account_realm, u.phone, u.job_title, u.email, u.avatar,
				u.default_dept_id, d.name
			FROM lmn_sys_user u
			LEFT JOIN lmn_sys_dept d ON d.id = u.default_dept_id
			WHERE u.emp_no = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapUser(rs) }, empNo).firstOrNull()
	}

	fun findById(id: Long): AuthUser? {
		val sql = """
			SELECT u.id, u.emp_no, u.name, u.password_hash, u.status, u.reserved,
				u.account_realm, u.phone, u.job_title, u.email, u.avatar,
				u.default_dept_id, d.name
			FROM lmn_sys_user u
			LEFT JOIN lmn_sys_dept d ON d.id = u.default_dept_id
			WHERE u.id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapUser(rs) }, id).firstOrNull()
	}

	fun roleCodes(userId: Long): List<String> {
		val sql = """
			SELECT r.code
			FROM lmn_sys_role r
			INNER JOIN lmn_sys_user_role ur ON ur.role_id = r.id
			WHERE ur.user_id = ? AND r.enabled = 1
			ORDER BY r.sort_order, r.id
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> rs.getString(1) }, userId)
	}

	/** 用户 → 角色 → 权限，得到权限码列表。hasAuthority 比对的就是这里查出的 code。 */
	fun permissionCodes(userId: Long): List<String> {
		val sql = """
			SELECT DISTINCT p.code
			FROM lmn_sys_permission p
			INNER JOIN lmn_sys_role_permission rp ON rp.permission_id = p.id
			INNER JOIN lmn_sys_user_role ur ON ur.role_id = rp.role_id
			INNER JOIN lmn_sys_role r ON r.id = ur.role_id
			WHERE ur.user_id = ? AND p.enabled = 1 AND r.enabled = 1
			ORDER BY p.code
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> rs.getString(1) }, userId)
	}

	/** 超管用：所有启用的权限码。 */
	fun allPermissionCodes(): List<String> {
		val sql = """
			SELECT code FROM lmn_sys_permission WHERE enabled = 1 ORDER BY sort_order, id
		""".trimIndent()
		return jdbc.query(sql) { rs, _ -> rs.getString(1) }
	}

	fun scopes(userId: Long): List<UserScope> {
		val sql = """
			SELECT scope_type, scope_code
			FROM lmn_sys_user_scope
			WHERE user_id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ ->
			UserScope(type = rs.getString(1), code = rs.getString(2))
		}, userId)
	}

	fun touchLastLogin(userId: Long, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_sys_user
			SET last_login_time = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			Timestamp.from(actor.at),
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			userId,
		)
	}

	fun updateProfile(
		userId: Long,
		phone: String?,
		jobTitle: String?,
		email: String?,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_sys_user
			SET phone = ?, job_title = ?, email = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			phone,
			jobTitle,
			email,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			userId,
		)
	}

	fun updateAvatar(userId: Long, avatar: String?, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_sys_user
			SET avatar = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			avatar,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			userId,
		)
	}

	fun updateDefaultDept(userId: Long, defaultDeptId: Long?, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_sys_user
			SET default_dept_id = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			defaultDeptId,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			userId,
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

	private fun mapUser(rs: ResultSet): AuthUser {
		return AuthUser(
			id = rs.getLong(1),
			empNo = rs.getString(2),
			name = rs.getString(3),
			passwordHash = rs.getString(4),
			status = rs.getInt(5),
			reserved = rs.getInt(6),
			accountRealm = rs.getString(7)?.trim()?.uppercase().orEmpty().ifBlank { "CLINICAL" },
			phone = rs.getString(8),
			jobTitle = rs.getString(9),
			email = rs.getString(10),
			avatar = rs.getString(11),
			defaultDeptId = rs.getObject(12) as Long?,
			defaultDeptName = rs.getString(13),
		)
	}
}
