package com.ljq.nursing.modules.user.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.audit.AuditTimes
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

/** 角色、权限、角色-权限绑定的 SQL。 */
@Repository
class RbacJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class RoleRow(
		val id: Long,
		val code: String,
		val name: String,
		val domain: String,
		val enabled: Int,
		val reserved: Int,
		val sortOrder: Int,
		val remark: String?,
		val createTime: Instant?,
		val createName: String?,
		val updateTime: Instant?,
		val updateName: String?,
	)

	data class PermRow(
		val id: Long,
		val code: String,
		val name: String,
		val domain: String,
		val type: Int,
		val parentId: Long?,
		val path: String?,
		val icon: String?,
		val sortOrder: Int,
		val enabled: Int,
		val createTime: Instant?,
		val createName: String?,
		val updateTime: Instant?,
		val updateName: String?,
	)

	/* ---------------- 角色 ---------------- */

	fun findAllRoles(domain: String? = null): List<RoleRow> {
		val sql = """
			SELECT id, code, name, domain, enabled, reserved, sort_order, remark,
				create_time, create_name, update_time, update_name
			FROM lmn_sys_role
			WHERE (? IS NULL OR domain = ?)
			ORDER BY sort_order, id
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRole(rs) }, domain, domain)
	}

	fun findEnabledRoles(domain: String? = null): List<RoleRow> {
		val sql = """
			SELECT id, code, name, domain, enabled, reserved, sort_order, remark,
				create_time, create_name, update_time, update_name
			FROM lmn_sys_role
			WHERE enabled = 1 AND (? IS NULL OR domain = ?)
			ORDER BY sort_order, id
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRole(rs) }, domain, domain)
	}

	fun findRoleById(id: Long): RoleRow? {
		val sql = """
			SELECT id, code, name, domain, enabled, reserved, sort_order, remark,
				create_time, create_name, update_time, update_name
			FROM lmn_sys_role
			WHERE id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRole(rs) }, id).firstOrNull()
	}

	fun roleExistsByCode(code: String): Boolean {
		return jdbc.query(
			"SELECT 1 FROM lmn_sys_role WHERE code = ?",
			{ _, _ -> 1 },
			code,
		).isNotEmpty()
	}

	fun insertRole(
		code: String,
		name: String,
		domain: String,
		sortOrder: Int,
		remark: String?,
		actor: AuditActor,
	): Long {
		val sql = """
			INSERT INTO lmn_sys_role (
				code, name, domain, enabled, reserved, sort_order, remark,
				create_time, create_by, create_name
			)
			VALUES (?, ?, ?, 1, 0, ?, ?, ?, ?, ?)
		""".trimIndent()
		return jdbc.insertWithIdentity(sql) { ps ->
			ps.setString(1, code)
			ps.setString(2, name)
			ps.setString(3, domain)
			ps.setInt(4, sortOrder)
			ps.setString(5, remark)
			ps.setTimestamp(6, Timestamp.from(actor.at))
			ps.setString(7, actor.empNo)
			ps.setString(8, actor.name)
		}
	}

	fun updateRole(
		id: Long,
		name: String,
		sortOrder: Int,
		remark: String?,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_sys_role
			SET name = ?, sort_order = ?, remark = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			name,
			sortOrder,
			remark,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun updateRoleStatus(id: Long, enabled: Int, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_sys_role SET enabled = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			enabled,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun deleteRole(id: Long) {
		jdbc.update("DELETE FROM lmn_sys_role WHERE id = ?", id)
	}

	/** 角色 → 绑定账号数 */
	fun roleUserCounts(): Map<Long, Long> {
		val sql = """
			SELECT role_id, COUNT(1)
			FROM lmn_sys_user_role
			GROUP BY role_id
		""".trimIndent()
		val map = LinkedHashMap<Long, Long>()
		jdbc.query(sql) { rs -> map[rs.getLong(1)] = rs.getLong(2) }
		return map
	}

	fun roleUserCount(roleId: Long): Long {
		return jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_sys_user_role WHERE role_id = ?",
			Long::class.javaObjectType,
			roleId,
		) ?: 0
	}

	fun replaceRolePermissions(roleId: Long, permissionIds: List<Long>, actor: AuditActor) {
		jdbc.update("DELETE FROM lmn_sys_role_permission WHERE role_id = ?", roleId)
		if (permissionIds.isNotEmpty()) {
			jdbc.batchUpdate(
				"""
				INSERT INTO lmn_sys_role_permission (
					role_id, permission_id, create_time, create_by, create_name
				) VALUES (?, ?, ?, ?, ?)
				""".trimIndent(),
				permissionIds.map {
					arrayOf<Any>(
						roleId,
						it,
						Timestamp.from(actor.at),
						actor.empNo,
						actor.name,
					)
				},
			)
		}
		jdbc.update(
			"""
			UPDATE lmn_sys_role SET update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			roleId,
		)
	}

	/** 角色 → 权限 id（含停用权限，编辑时原样展示绑定关系） */
	fun rolePermissionIds(): Map<Long, List<Long>> {
		val sql = """
			SELECT role_id, permission_id
			FROM lmn_sys_role_permission
			ORDER BY role_id, permission_id
		""".trimIndent()
		val map = LinkedHashMap<Long, MutableList<Long>>()
		jdbc.query(sql) { rs ->
			map.getOrPut(rs.getLong(1)) { mutableListOf() }.add(rs.getLong(2))
		}
		return map
	}

	/** 角色 → 启用权限编码（登录态、只读展示用） */
	fun permissionCodesByRole(): Map<Long, List<String>> {
		val sql = """
			SELECT rp.role_id, p.code
			FROM lmn_sys_role_permission rp
			INNER JOIN lmn_sys_permission p ON p.id = rp.permission_id AND p.enabled = 1
			ORDER BY rp.role_id, p.sort_order, p.id
		""".trimIndent()
		val map = LinkedHashMap<Long, MutableList<String>>()
		jdbc.query(sql) { rs ->
			map.getOrPut(rs.getLong(1)) { mutableListOf() }.add(rs.getString(2))
		}
		return map
	}

	fun countPermissions(permissionIds: List<Long>): Long {
		val placeholders = permissionIds.joinToString(",") { "?" }
		return jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_sys_permission WHERE id IN ($placeholders)",
			Long::class.javaObjectType,
			*permissionIds.toTypedArray(),
		) ?: 0
	}

	fun permissionCodesByIds(permissionIds: List<Long>): List<String> {
		if (permissionIds.isEmpty()) return emptyList()
		val placeholders = permissionIds.joinToString(",") { "?" }
		return jdbc.query(
			"SELECT code FROM lmn_sys_permission WHERE id IN ($placeholders)",
			{ rs, _ -> rs.getString(1) },
			*permissionIds.toTypedArray(),
		)
	}

	fun permissionIdsByCodes(codes: Collection<String>): Set<Long> {
		if (codes.isEmpty()) return emptySet()
		val placeholders = codes.joinToString(",") { "?" }
		return jdbc.query(
			"SELECT id FROM lmn_sys_permission WHERE code IN ($placeholders)",
			{ rs, _ -> rs.getLong(1) },
			*codes.toTypedArray(),
		).toSet()
	}

	/* ---------------- 权限点 ---------------- */

	fun findAllPermissions(domain: String? = null): List<PermRow> {
		val sql = """
			SELECT id, code, name, domain, type, parent_id, path, icon, sort_order, enabled,
				create_time, create_name, update_time, update_name
			FROM lmn_sys_permission
			WHERE (? IS NULL OR domain = ?)
			ORDER BY sort_order, id
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapPerm(rs) }, domain, domain)
	}

	fun findEnabledPermissions(domain: String? = null): List<PermRow> {
		val sql = """
			SELECT id, code, name, domain, type, parent_id, path, icon, sort_order, enabled,
				create_time, create_name, update_time, update_name
			FROM lmn_sys_permission
			WHERE enabled = 1 AND (? IS NULL OR domain = ?)
			ORDER BY sort_order, id
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapPerm(rs) }, domain, domain)
	}

	fun findPermissionById(id: Long): PermRow? {
		val sql = """
			SELECT id, code, name, domain, type, parent_id, path, icon, sort_order, enabled,
				create_time, create_name, update_time, update_name
			FROM lmn_sys_permission
			WHERE id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapPerm(rs) }, id).firstOrNull()
	}

	fun permissionExistsByCode(code: String): Boolean {
		return jdbc.query(
			"SELECT 1 FROM lmn_sys_permission WHERE code = ?",
			{ _, _ -> 1 },
			code,
		).isNotEmpty()
	}

	fun findParentId(id: Long): Long? {
		return jdbc.query(
			"SELECT parent_id FROM lmn_sys_permission WHERE id = ?",
			{ rs, _ -> rs.getObject(1) as Long? },
			id,
		).firstOrNull()
	}

	fun insertPermission(
		code: String,
		name: String,
		domain: String,
		type: Int,
		parentId: Long?,
		path: String?,
		icon: String?,
		sortOrder: Int,
		actor: AuditActor,
	): Long {
		val sql = """
			INSERT INTO lmn_sys_permission (
				code, name, domain, type, parent_id, path, icon, sort_order, enabled,
				create_time, create_by, create_name
			)
			VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?)
		""".trimIndent()
		return jdbc.insertWithIdentity(sql) { ps ->
			ps.setString(1, code)
			ps.setString(2, name)
			ps.setString(3, domain)
			ps.setInt(4, type)
			ps.setObject(5, parentId)
			ps.setString(6, path)
			ps.setString(7, icon)
			ps.setInt(8, sortOrder)
			ps.setTimestamp(9, Timestamp.from(actor.at))
			ps.setString(10, actor.empNo)
			ps.setString(11, actor.name)
		}
	}

	fun updatePermission(
		id: Long,
		name: String,
		domain: String,
		type: Int,
		parentId: Long?,
		path: String?,
		icon: String?,
		sortOrder: Int,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_sys_permission
			SET name = ?, domain = ?, type = ?, parent_id = ?, path = ?, icon = ?, sort_order = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			name,
			domain,
			type,
			parentId,
			path,
			icon,
			sortOrder,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun updatePermissionStatus(id: Long, enabled: Int, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_sys_permission SET enabled = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			enabled,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun deletePermission(id: Long) {
		jdbc.update("DELETE FROM lmn_sys_permission WHERE id = ?", id)
	}

	fun countChildren(permissionId: Long): Long {
		return jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_sys_permission WHERE parent_id = ?",
			Long::class.javaObjectType,
			permissionId,
		) ?: 0
	}

	fun countRoleBindings(permissionId: Long): Long {
		return jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_sys_role_permission WHERE permission_id = ?",
			Long::class.javaObjectType,
			permissionId,
		) ?: 0
	}

	private fun mapRole(rs: ResultSet): RoleRow {
		return RoleRow(
			id = rs.getLong(1),
			code = rs.getString(2),
			name = rs.getString(3),
			domain = rs.getString(4)?.trim()?.uppercase().orEmpty().ifBlank { "CLINICAL" },
			enabled = rs.getInt(5),
			reserved = rs.getInt(6),
			sortOrder = rs.getInt(7),
			remark = rs.getString(8),
			createTime = AuditTimes.read(rs, 9),
			createName = rs.getString(10),
			updateTime = AuditTimes.read(rs, 11),
			updateName = rs.getString(12),
		)
	}

	private fun mapPerm(rs: ResultSet): PermRow {
		return PermRow(
			id = rs.getLong(1),
			code = rs.getString(2),
			name = rs.getString(3),
			domain = rs.getString(4),
			type = rs.getInt(5),
			parentId = rs.getObject(6) as Long?,
			path = rs.getString(7),
			icon = rs.getString(8),
			sortOrder = rs.getInt(9),
			enabled = rs.getInt(10),
			createTime = AuditTimes.read(rs, 11),
			createName = rs.getString(12),
			updateTime = AuditTimes.read(rs, 13),
			updateName = rs.getString(14),
		)
	}
}
