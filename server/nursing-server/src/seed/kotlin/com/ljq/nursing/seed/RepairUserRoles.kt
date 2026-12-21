package com.ljq.nursing.seed

import java.sql.Connection

/**
 * 修复「还原 RBAC 后账号没角色」：
 * 1) 删除指向不存在角色的孤儿 user_role
 * 2) 对仍无任何角色的启用非超管账号，按职称启发式挂默认角色（护士长→HEAD_NURSE，医生→DOCTOR，其余→NURSE）
 * 3) 确保内置超管有 ADMIN
 *
 * 运行：`gradlew repairUserRoles`
 *
 * 职工与角色绑定以 HIS EMPLOYEE_SYNC 为准；本任务只按角色编码修复已有用户的 user_role。
 * **不必**为修角色去 `createSheetTables` 整库重建。
 */
fun main() {
	SeedDb.open(RepairUserRoles::class.java).use { conn ->
		conn.autoCommit = false
		try {
			val report = repairUserRoles(conn)
			conn.commit()
			report.forEach(::println)
		} catch (ex: Exception) {
			conn.rollback()
			throw ex
		}
	}
}

private object RepairUserRoles

internal fun repairUserRoles(conn: Connection): List<String> {
	val lines = ArrayList<String>()
	if (!tableExistsSimple(conn, "lmn_sys_user_role") || !tableExistsSimple(conn, "lmn_sys_role")) {
		return listOf("跳过：缺用户角色表")
	}
	val orphans = conn.createStatement().use { st ->
		st.executeUpdate(
			"""
			DELETE ur FROM lmn_sys_user_role ur
			LEFT JOIN lmn_sys_role r ON r.id = ur.role_id
			WHERE r.id IS NULL
			""".trimIndent(),
		)
	}
	lines += "删除孤儿用户-角色 $orphans"

	val adminN = conn.createStatement().use { st ->
		st.executeUpdate(
			"""
			INSERT IGNORE INTO lmn_sys_user_role (user_id, role_id, create_time, create_by, create_name)
			SELECT u.id, r.id, CURRENT_TIMESTAMP, 'SYSTEM', 'repairUserRoles'
			FROM lmn_sys_user u, lmn_sys_role r
			WHERE u.reserved = 1 AND r.code = 'ADMIN'
			""".trimIndent(),
		)
	}
	lines += "超管 ADMIN 绑定 $adminN"

	data class Need(val userId: Long, val empNo: String, val roleCode: String)
	val needs = ArrayList<Need>()
	conn.createStatement().use { st ->
		st.executeQuery(
			"""
			SELECT u.id, u.emp_no, IFNULL(u.job_title,''), IFNULL(u.source,'')
			FROM lmn_sys_user u
			WHERE u.status = 1 AND u.reserved = 0
			  AND NOT EXISTS (
				SELECT 1 FROM lmn_sys_user_role ur
				INNER JOIN lmn_sys_role r ON r.id = ur.role_id AND r.enabled = 1
				WHERE ur.user_id = u.id
			  )
			ORDER BY u.id
			""".trimIndent(),
		).use { rs ->
			while (rs.next()) {
				val id = rs.getLong(1)
				val emp = rs.getString(2).trim()
				val title = rs.getString(3).trim()
				val role = when {
					title.contains("护士长") || title.contains("护长") -> "HEAD_NURSE"
					title.contains("医生") || title.contains("医师") -> "DOCTOR"
					else -> "NURSE"
				}
				needs += Need(id, emp, role)
			}
		}
	}
	var linked = 0
	conn.prepareStatement(
		"""
		INSERT IGNORE INTO lmn_sys_user_role (user_id, role_id, create_time, create_by, create_name)
		SELECT ?, r.id, CURRENT_TIMESTAMP, 'SYSTEM', 'repairUserRoles'
		FROM lmn_sys_role r WHERE r.code = ? AND r.enabled = 1
		""".trimIndent(),
	).use { ps ->
		for (n in needs) {
			ps.setLong(1, n.userId)
			ps.setString(2, n.roleCode)
			linked += ps.executeUpdate()
		}
	}
	lines += "无角色账号补绑 $linked / ${needs.size}"
	if (needs.isNotEmpty()) {
		val sample = needs.take(8).joinToString { "${it.empNo}→${it.roleCode}" }
		lines += "示例：$sample"
	}
	return lines
}

private fun tableExistsSimple(conn: Connection, table: String): Boolean {
	conn.prepareStatement(
		"""
		SELECT COUNT(1) FROM information_schema.TABLES
		WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?
		""".trimIndent(),
	).use { ps ->
		ps.setString(1, table)
		ps.executeQuery().use { rs -> return rs.next() && rs.getInt(1) > 0 }
	}
}
