package com.ljq.nursing.modules.user.infra.rbac

import com.ljq.nursing.common.audit.AuditActor
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp

/** 用户角色与数据范围关系。 */
@Repository
class UserRbacJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	/** 覆盖数据范围；空列表表示清空 */
	fun replaceScopes(userId: Long, scopes: List<Pair<String, String>>, actor: AuditActor) {
		jdbc.update("DELETE FROM lmn_sys_user_scope WHERE user_id = ?", userId)
		if (scopes.isEmpty()) return
		jdbc.batchUpdate(
			"""
			INSERT INTO lmn_sys_user_scope (user_id, scope_type, scope_code, create_time, create_by, create_name)
			VALUES (?, ?, ?, ?, ?, ?)
			""".trimIndent(),
			scopes.map { (type, code) ->
				arrayOf<Any>(
					userId,
					type,
					code,
					Timestamp.from(actor.at),
					actor.empNo,
					actor.name,
				)
			},
		)
	}

	/** HIS 同步批量替换目标账号的病区范围；未传入的账号保持原范围。 */
	fun replaceWardScopesBatch(wardCodeByUser: Map<Long, String>, actor: AuditActor) {
		if (wardCodeByUser.isEmpty()) return
		val userIds = wardCodeByUser.keys.toList()
		val placeholders = userIds.joinToString(",") { "?" }
		jdbc.update("DELETE FROM lmn_sys_user_scope WHERE user_id IN ($placeholders)", *userIds.toTypedArray())
		val timestamp = Timestamp.from(actor.at)
		jdbc.batchUpdate(
			"""
			INSERT INTO lmn_sys_user_scope (user_id, scope_type, scope_code, create_time, create_by, create_name)
			VALUES (?, 'WARD', ?, ?, ?, ?)
			""".trimIndent(),
			wardCodeByUser.map { (userId, wardCode) ->
				arrayOf<Any>(userId, wardCode, timestamp, actor.empNo, actor.name)
			},
		)
	}

	/** 全部用户 → 数据范围 code 列表 */
	fun scopeCodesByUser(): Map<Long, List<String>> = scopeCodesByUserIds(null)

	fun scopeCodesByUserIds(userIds: Collection<Long>?): Map<Long, List<String>> {
		if (userIds != null && userIds.isEmpty()) return emptyMap()
		val sql = StringBuilder(
			"""
			SELECT user_id, scope_code
			FROM lmn_sys_user_scope
			""".trimIndent(),
		)
		val args = mutableListOf<Any>()
		if (userIds != null) {
			val placeholders = userIds.joinToString(",") { "?" }
			sql.append(" WHERE user_id IN ($placeholders)")
			args.addAll(userIds)
		}
		sql.append(" ORDER BY user_id, scope_type, scope_code")
		val map = LinkedHashMap<Long, MutableList<String>>()
		jdbc.query(sql.toString(), { rs ->
			val userId = rs.getLong(1)
			map.getOrPut(userId) { mutableListOf() }.add(rs.getString(2))
		}, *args.toTypedArray())
		return map
	}

	fun replaceRoles(userId: Long, roleIds: List<Long>, actor: AuditActor) {
		jdbc.update("DELETE FROM lmn_sys_user_role WHERE user_id = ?", userId)
		if (roleIds.isNotEmpty()) {
			jdbc.batchUpdate(
				"""
				INSERT INTO lmn_sys_user_role (user_id, role_id, create_time, create_by, create_name)
				VALUES (?, ?, ?, ?, ?)
				""".trimIndent(),
				roleIds.map {
					arrayOf<Any>(
						userId,
						it,
						Timestamp.from(actor.at),
						actor.empNo,
						actor.name,
					)
				},
			)
		}
	}

	/** HIS 同步批量替换目标账号的单一角色；未传入的账号保持原角色。 */
	fun replaceRolesBatch(roleByUser: Map<Long, Long>, actor: AuditActor) {
		if (roleByUser.isEmpty()) return
		val userIds = roleByUser.keys.toList()
		val placeholders = userIds.joinToString(",") { "?" }
		jdbc.update("DELETE FROM lmn_sys_user_role WHERE user_id IN ($placeholders)", *userIds.toTypedArray())
		val timestamp = Timestamp.from(actor.at)
		jdbc.batchUpdate(
			"""
			INSERT INTO lmn_sys_user_role (user_id, role_id, create_time, create_by, create_name)
			VALUES (?, ?, ?, ?, ?)
			""".trimIndent(),
			roleByUser.map { (userId, roleId) ->
				arrayOf<Any>(userId, roleId, timestamp, actor.empNo, actor.name)
			},
		)
	}

	fun findRoleIdsByUser(userId: Long): List<Long> {
		return jdbc.query(
			"SELECT role_id FROM lmn_sys_user_role WHERE user_id = ? ORDER BY role_id",
			{ rs, _ -> rs.getLong(1) },
			userId,
		)
	}

	fun countRoles(roleIds: List<Long>): Long {
		val placeholders = roleIds.joinToString(",") { "?" }
		return jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_sys_role WHERE id IN ($placeholders)",
			Long::class.javaObjectType,
			*roleIds.toTypedArray(),
		) ?: 0
	}

	/** 全部用户 → 角色编码（仅启用角色） */
	fun roleCodesByUser(): Map<Long, List<String>> = roleCodesByUserIds(null)

	fun roleCodesByUserIds(userIds: Collection<Long>?): Map<Long, List<String>> {
		if (userIds != null && userIds.isEmpty()) return emptyMap()
		val sql = StringBuilder(
			"""
			SELECT ur.user_id, r.code
			FROM lmn_sys_user_role ur
			INNER JOIN lmn_sys_role r ON r.id = ur.role_id AND r.enabled = 1
			""".trimIndent(),
		)
		val args = mutableListOf<Any>()
		if (userIds != null) {
			val placeholders = userIds.joinToString(",") { "?" }
			sql.append(" WHERE ur.user_id IN ($placeholders)")
			args.addAll(userIds)
		}
		sql.append(" ORDER BY ur.user_id, r.sort_order, r.id")
		val map = LinkedHashMap<Long, MutableList<String>>()
		jdbc.query(sql.toString(), { rs ->
			map.getOrPut(rs.getLong(1)) { mutableListOf() }.add(rs.getString(2))
		}, *args.toTypedArray())
		return map
	}

	/** 用户 → 启用角色名称（下拉展示）。 */
	fun roleNamesByUserIds(userIds: Collection<Long>?): Map<Long, List<String>> {
		return roleCodeNamePairsByUserIds(userIds).mapValues { (_, pairs) -> pairs.map { it.second } }
	}

	/** 用户 → (角色编码, 角色名称)，顺序与角色 sort_order 一致；编码与名称一一对应。 */
	fun roleCodeNamePairsByUserIds(userIds: Collection<Long>?): Map<Long, List<Pair<String, String>>> {
		if (userIds != null && userIds.isEmpty()) return emptyMap()
		val sql = StringBuilder(
			"""
			SELECT ur.user_id, r.code, r.name
			FROM lmn_sys_user_role ur
			INNER JOIN lmn_sys_role r ON r.id = ur.role_id AND r.enabled = 1
			""".trimIndent(),
		)
		val args = mutableListOf<Any>()
		if (userIds != null) {
			val placeholders = userIds.joinToString(",") { "?" }
			sql.append(" WHERE ur.user_id IN ($placeholders)")
			args.addAll(userIds)
		}
		sql.append(" ORDER BY ur.user_id, r.sort_order, r.id")
		val map = LinkedHashMap<Long, MutableList<Pair<String, String>>>()
		jdbc.query(sql.toString(), { rs ->
			val code = rs.getString(2)?.trim().orEmpty()
			val name = rs.getString(3)?.trim().orEmpty()
			if (code.isEmpty() || name.isEmpty()) return@query
			val list = map.getOrPut(rs.getLong(1)) { mutableListOf() }
			if (list.none { it.first.equals(code, ignoreCase = true) }) {
				list.add(code to name)
			}
		}, *args.toTypedArray())
		return map
	}
}
