package com.ljq.nursing.seed

/**
 * 现网权限整理：统一「药品核对」展示名，并清理已收归 clinical:bedside 的
 * 旧「输血核对」权限码。`gradlew renameCheckPermLabels`
 */
private object RenameCheckPermLabels

fun main() {
	SeedDb.open(RenameCheckPermLabels::class.java).use { conn ->
		conn.createStatement().use { st ->
			val n1 = st.executeUpdate(
				"UPDATE lmn_sys_permission SET name='药品核对' WHERE code='clinical:dispense'",
			)
			val n2 = st.executeUpdate(
				"""
				DELETE FROM lmn_sys_role_permission
				WHERE permission_id IN (SELECT id FROM lmn_sys_permission WHERE code='clinical:blood-check')
				""".trimIndent(),
			)
			val n3 = st.executeUpdate("DELETE FROM lmn_sys_permission WHERE code='clinical:blood-check'")
			println("updated dispense=$n1 removed_role_perm=$n2 removed_permission=$n3")
		}
	}
}
