package com.ljq.nursing.seed

import java.io.File
import java.sql.Connection
import java.sql.ResultSet
import java.sql.Types
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 元数据 / 系统配置 / 角色权限 SQL 导出与还原（供 [exportPlatBaseline] / [restorePlatBaseline] 复用）。
 * 入口已收拢为 `gradlew exportPlatBaseline` / `restorePlatBaseline`。
 */
@Deprecated("改用 exportPlatBaseline", ReplaceWith("mainExportPlatBaseline()"))
fun mainExportConfigBaseline() = mainExportPlatBaseline()

@Deprecated("改用 restorePlatBaseline", ReplaceWith("mainRestorePlatBaseline()"))
fun mainRestoreConfigBaseline() = mainRestorePlatBaseline()

/** 供 createSheetTables：快照还原后若元数据/系统配置/角色/权限为空，再灌 restore/ 基线。 */
internal fun restoreBaselineIfEmpty(conn: Connection, dir: File = resolveRestoreDir()) {
	val metaN = countRows(conn, "lmn_sys_metadata")
	val permN = countRows(conn, "lmn_sys_permission")
	val cfgN = countRows(conn, "lmn_sys_config")
	val roleN = countRows(conn, "lmn_sys_role")
	if (metaN > 0 && permN > 0 && cfgN > 0 && roleN > 0) {
		println("配置已有数据（metadata=$metaN config=$cfgN role=$roleN permission=$permN），跳过 restore/ 基线")
		return
	}
	println("配置为空或部分为空（metadata=$metaN config=$cfgN role=$roleN permission=$permN），从 restore/ 灌入基线…")
	restoreBaseline(conn, dir)
}

internal fun restoreBaseline(conn: Connection, dir: File) {
	val metaFile = File(dir, "lmn_sys_metadata.sql")
	val configFile = File(dir, "lmn_sys_config.sql")
	val rbacFile = File(dir, "lmn_sys_rbac.sql")
	require(metaFile.isFile) { "缺少 ${metaFile.absolutePath}，请先 gradlew exportPlatBaseline" }
	require(rbacFile.isFile) { "缺少 ${rbacFile.absolutePath}，请先 gradlew exportPlatBaseline" }
	// 角色表会 DELETE 再 INSERT（新 id）。外键关闭时 user_role 不会级联清掉，会指向旧 role_id → 账号「没角色」。
	// 还原前按「工号 + 角色编码」快照，还原后再按编码重绑。
	val userRoleByCode = snapshotUserRolesByCode(conn)
	conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=0") }
	try {
		runSqlScript(conn, metaFile.readText(Charsets.UTF_8))
		if (configFile.isFile && tableExists(conn, "lmn_sys_config")) {
			runSqlScript(conn, configFile.readText(Charsets.UTF_8))
		}
		runSqlScript(conn, rbacFile.readText(Charsets.UTF_8))
		val phaseFile = File(dir, "lmn_bedside_flow_step.sql")
		if (phaseFile.isFile && tableExists(conn, "lmn_bedside_flow_step")) {
			runSqlScript(conn, phaseFile.readText(Charsets.UTF_8))
		}
	} finally {
		conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=1") }
	}
	relinkUserRolesByCode(conn, userRoleByCode)
}

/**
 * 仅重灌角色/权限基线（保留账号行）。
 * 用于 createSheetTables 快照还原后对齐当前契约（含 role.domain、新权限码）。
 */
internal fun restoreRbacBaseline(conn: Connection, dir: File = resolveRestoreDir()) {
	val rbacFile = File(dir, "lmn_sys_rbac.sql")
	require(rbacFile.isFile) { "缺少 ${rbacFile.absolutePath}，请先 gradlew exportPlatBaseline" }
	val userRoleByCode = snapshotUserRolesByCode(conn)
	conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=0") }
	try {
		runSqlScript(conn, rbacFile.readText(Charsets.UTF_8))
	} finally {
		conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=1") }
	}
	relinkUserRolesByCode(conn, userRoleByCode)
	patchUserAccountRealms(conn)
	println("已从 restore/ 重灌角色权限，并按角色回填 account_realm")
}

/** 按挂载角色回填账号归属（快照缺列时默认 CLINICAL）。 */
internal fun patchUserAccountRealms(conn: Connection) {
	if (!tableExists(conn, "lmn_sys_user") || !tableExists(conn, "lmn_sys_user_role") || !tableExists(conn, "lmn_sys_role")) {
		return
	}
	conn.createStatement().use { st ->
		st.executeUpdate("UPDATE lmn_sys_user SET account_realm = 'PLAT' WHERE reserved = 1")
		st.executeUpdate(
			"""
			UPDATE lmn_sys_user u
			SET account_realm = 'QC'
			WHERE u.reserved = 0
			  AND EXISTS (
				SELECT 1 FROM lmn_sys_user_role ur
				INNER JOIN lmn_sys_role r ON r.id = ur.role_id
				WHERE ur.user_id = u.id AND r.code = 'QC_OFFICER'
			  )
			""".trimIndent(),
		)
		st.executeUpdate(
			"""
			UPDATE lmn_sys_user u
			SET account_realm = 'PLAT'
			WHERE u.reserved = 0
			  AND EXISTS (
				SELECT 1 FROM lmn_sys_user_role ur
				INNER JOIN lmn_sys_role r ON r.id = ur.role_id
				WHERE ur.user_id = u.id AND r.code = 'IMPLEMENTER'
			  )
			""".trimIndent(),
		)
	}
}

/** 还原前：有效的 (emp_no, role_code)。孤儿 role_id（角色已不存在）无法恢复编码，丢弃。 */
private fun snapshotUserRolesByCode(conn: Connection): List<Pair<String, String>> {
	if (!tableExists(conn, "lmn_sys_user_role") || !tableExists(conn, "lmn_sys_user") || !tableExists(conn, "lmn_sys_role")) {
		return emptyList()
	}
	val out = ArrayList<Pair<String, String>>()
	conn.createStatement().use { st ->
		st.executeQuery(
			"""
			SELECT u.emp_no, r.code
			FROM lmn_sys_user_role ur
			INNER JOIN lmn_sys_user u ON u.id = ur.user_id
			INNER JOIN lmn_sys_role r ON r.id = ur.role_id
			WHERE TRIM(IFNULL(u.emp_no,'')) <> '' AND TRIM(IFNULL(r.code,'')) <> ''
			ORDER BY u.emp_no, r.code
			""".trimIndent(),
		).use { rs ->
			while (rs.next()) {
				out += rs.getString(1).trim() to rs.getString(2).trim()
			}
		}
	}
	println("已快照用户-角色 ${out.size} 条（按角色编码，供 RBAC 还原后重绑）")
	return out
}

/** 清掉指向不存在角色的孤儿行，再按编码写回。 */
private fun relinkUserRolesByCode(conn: Connection, pairs: List<Pair<String, String>>) {
	if (!tableExists(conn, "lmn_sys_user_role")) return
	val orphans = conn.createStatement().use { st ->
		st.executeUpdate(
			"""
			DELETE ur FROM lmn_sys_user_role ur
			LEFT JOIN lmn_sys_role r ON r.id = ur.role_id
			WHERE r.id IS NULL
			""".trimIndent(),
		)
	}
	if (orphans > 0) println("已删除孤儿用户-角色 $orphans 条")
	if (pairs.isEmpty()) return
	var linked = 0
	conn.prepareStatement(
		"""
		INSERT IGNORE INTO lmn_sys_user_role (user_id, role_id, create_time, create_by, create_name)
		SELECT u.id, r.id, CURRENT_TIMESTAMP, 'SYSTEM', 'RBAC还原重绑'
		FROM lmn_sys_user u, lmn_sys_role r
		WHERE u.emp_no = ? AND r.code = ?
		""".trimIndent(),
	).use { ps ->
		for ((empNo, roleCode) in pairs) {
			ps.setString(1, empNo)
			ps.setString(2, roleCode)
			linked += ps.executeUpdate()
		}
	}
	println("已按角色编码重绑用户-角色 $linked 条（快照 ${pairs.size}）")
}

private object ConfigBaseline

private val TS: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

internal fun resolveRestoreDir(): File {
	val candidates = listOf(
		File("restore"),
		File("nursing-server/restore"),
		File("server/nursing-server/restore"),
	)
	for (c in candidates) {
		if (File(c, "lmn_sys_metadata.sql").isFile) return c
	}
	// cwd = nursing-server（本模块目录）
	if (File("build.gradle.kts").isFile && File("src").isDirectory && !File("nursing-server").isDirectory) {
		val d = File("restore")
		d.mkdirs()
		return d
	}
	// cwd = server/（export/restore 任务）或仓库根
	val fromRoot = if (File("nursing-server/src").isDirectory) {
		File("nursing-server/restore")
	} else {
		File("server/nursing-server/restore")
	}
	fromRoot.mkdirs()
	return fromRoot
}

private fun countRows(conn: Connection, table: String): Int {
	if (!tableExists(conn, table)) return 0
	conn.createStatement().use { st ->
		st.executeQuery("SELECT COUNT(1) FROM `$table`").use { rs ->
			rs.next()
			return rs.getInt(1)
		}
	}
}

private fun tableExists(conn: Connection, table: String): Boolean {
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

internal fun exportSysConfigSql(conn: Connection): String {
	if (!tableExists(conn, "lmn_sys_config")) {
		return buildString {
			appendLine("-- =============================================================================")
			appendLine("-- 还原：lmn_sys_config（表不存在，空脚本）")
			appendLine("-- =============================================================================")
			appendLine("SET NAMES utf8mb4;")
		}
	}
	val cols = listOf(
		"enabled", "cfg_group", "cfg_key", "cfg_value",
		"name", "remark", "sort_no", "create_time", "create_by", "create_name",
	)
	val rows = ArrayList<String>()
	conn.createStatement().use { st ->
		st.executeQuery(
			"SELECT ${cols.joinToString(",") { "`$it`" }} FROM lmn_sys_config ORDER BY cfg_group, sort_no, cfg_key",
		).use { rs ->
			while (rs.next()) {
				rows += "(" + cols.indices.joinToString(", ") { i -> sqlLiteral(rs, i + 1) } + ")"
			}
		}
	}
	return buildString {
		appendLine("-- =============================================================================")
		appendLine("-- 还原：lmn_sys_config（${LocalDateTime.now().format(TS)}，共 ${rows.size} 行）")
		appendLine("-- =============================================================================")
		appendLine("SET NAMES utf8mb4;")
		appendLine("SET time_zone = '+08:00';")
		appendLine()
		appendLine("START TRANSACTION;")
		appendLine()
		appendLine("DELETE FROM lmn_sys_config;")
		appendLine()
		if (rows.isNotEmpty()) {
			appendLine("INSERT INTO lmn_sys_config (${cols.joinToString(", ") { "`$it`" }}) VALUES")
			rows.forEachIndexed { idx, row ->
				append(row)
				appendLine(if (idx == rows.lastIndex) ";" else ",")
			}
			appendLine()
		}
		appendLine("COMMIT;")
	}
}

internal fun exportMetadataSql(conn: Connection): String {
	require(tableExists(conn, "lmn_sys_metadata")) { "表不存在: lmn_sys_metadata" }
	val cols = listOf(
		"enabled", "category", "code", "name", "sort_order",
		"reserved1", "reserved2", "remark",
		"create_time", "create_by", "create_name",
	)
	val rows = ArrayList<String>()
	conn.createStatement().use { st ->
		st.executeQuery(
			"SELECT ${cols.joinToString(",") { "`$it`" }} FROM lmn_sys_metadata ORDER BY category, sort_order, code",
		).use { rs ->
			while (rs.next()) {
				rows += "(" + cols.indices.joinToString(", ") { i -> sqlLiteral(rs, i + 1) } + ")"
			}
		}
	}
	return buildString {
		appendLine("-- =============================================================================")
		appendLine("-- 还原：lmn_sys_metadata（${LocalDateTime.now().format(TS)}，共 ${rows.size} 行）")
		appendLine("-- =============================================================================")
		appendLine("SET NAMES utf8mb4;")
		appendLine("SET time_zone = '+08:00';")
		appendLine()
		appendLine("START TRANSACTION;")
		appendLine()
		appendLine("DELETE FROM lmn_sys_metadata;")
		appendLine()
		if (rows.isNotEmpty()) {
			appendLine("INSERT INTO lmn_sys_metadata (${cols.joinToString(", ") { "`$it`" }}) VALUES")
			rows.forEachIndexed { idx, row ->
				append(row)
				appendLine(if (idx == rows.lastIndex) ";" else ",")
			}
			appendLine()
		}
		appendLine("COMMIT;")
	}
}

internal fun exportRbacSql(conn: Connection): String {
	data class Role(
		val code: String,
		val name: String,
		val domain: String,
		val enabled: Int,
		val reserved: Int,
		val sortOrder: Int,
		val remark: String?,
	)
	data class Perm(
		val code: String,
		val name: String,
		val domain: String,
		val type: Int,
		val parentCode: String?,
		val path: String?,
		val icon: String?,
		val sortOrder: Int,
		val enabled: Int,
	)
	data class Rp(val roleCode: String, val permCode: String)

	val roles = ArrayList<Role>()
	conn.createStatement().use { st ->
		st.executeQuery(
			"SELECT code, name, domain, enabled, reserved, sort_order, remark FROM lmn_sys_role ORDER BY sort_order, id",
		).use { rs ->
			while (rs.next()) {
				roles += Role(
					rs.getString("code"),
					rs.getString("name"),
					rs.getString("domain"),
					rs.getInt("enabled"),
					rs.getInt("reserved"),
					rs.getInt("sort_order"),
					rs.getString("remark"),
				)
			}
		}
	}

	val perms = ArrayList<Perm>()
	conn.createStatement().use { st ->
		st.executeQuery(
			"""
			SELECT p.code, p.name, p.domain, p.type, parent.code AS parent_code, p.path, p.icon, p.sort_order, p.enabled
			FROM lmn_sys_permission p
			LEFT JOIN lmn_sys_permission parent ON parent.id = p.parent_id
			ORDER BY CASE WHEN p.parent_id IS NULL THEN 0 ELSE 1 END, p.sort_order, p.id
			""".trimIndent(),
		).use { rs ->
			while (rs.next()) {
				perms += Perm(
					rs.getString("code"),
					rs.getString("name"),
					rs.getString("domain"),
					rs.getInt("type"),
					rs.getString("parent_code"),
					rs.getString("path"),
					rs.getString("icon"),
					rs.getInt("sort_order"),
					rs.getInt("enabled"),
				)
			}
		}
	}

	val rps = ArrayList<Rp>()
	conn.createStatement().use { st ->
		st.executeQuery(
			"""
			SELECT r.code AS role_code, p.code AS perm_code
			FROM lmn_sys_role_permission rp
			INNER JOIN lmn_sys_role r ON r.id = rp.role_id
			INNER JOIN lmn_sys_permission p ON p.id = rp.permission_id
			ORDER BY r.code, p.code
			""".trimIndent(),
		).use { rs ->
			while (rs.next()) {
				rps += Rp(rs.getString("role_code"), rs.getString("perm_code"))
			}
		}
	}

	return buildString {
		appendLine("-- =============================================================================")
		appendLine("-- 还原：角色/权限（${LocalDateTime.now().format(TS)}）")
		appendLine("-- role=${roles.size} permission=${perms.size} role_permission=${rps.size}")
		appendLine("-- =============================================================================")
		appendLine("SET NAMES utf8mb4;")
		appendLine("SET time_zone = '+08:00';")
		appendLine()
		appendLine("START TRANSACTION;")
		appendLine()
		appendLine("DELETE FROM lmn_sys_role_permission;")
		appendLine("DELETE FROM lmn_sys_permission;")
		appendLine("DELETE FROM lmn_sys_role;")
		appendLine()
		for (r in roles) {
			append("INSERT INTO lmn_sys_role (code, name, domain, enabled, reserved, sort_order, remark, create_time, create_by, create_name) VALUES (")
			append(sqlStr(r.code)).append(", ")
			append(sqlStr(r.name)).append(", ")
			append(sqlStr(r.domain)).append(", ")
			append(r.enabled).append(", ")
			append(r.reserved).append(", ")
			append(r.sortOrder).append(", ")
			append(sqlStr(r.remark)).append(", CURRENT_TIMESTAMP, 'SYSTEM', '快照还原');\n")
		}
		appendLine()
		fun appendPerm(p: Perm, parentExpr: String) {
			append("INSERT INTO lmn_sys_permission (code, name, domain, type, parent_id, path, icon, sort_order, enabled, create_time, create_by, create_name) VALUES (")
			append(sqlStr(p.code)).append(", ")
			append(sqlStr(p.name)).append(", ")
			append(sqlStr(p.domain)).append(", ")
			append(p.type).append(", ")
			append(parentExpr).append(", ")
			append(sqlStr(p.path)).append(", ")
			append(sqlStr(p.icon)).append(", ")
			append(p.sortOrder).append(", ")
			append(p.enabled).append(", CURRENT_TIMESTAMP, 'SYSTEM', '快照还原');\n")
		}
		for (p in perms.filter { it.parentCode == null }) {
			appendPerm(p, "NULL")
		}
		for (p in perms.filter { it.parentCode != null }) {
			appendPerm(p, "(SELECT id FROM (SELECT id FROM lmn_sys_permission WHERE code = ${sqlStr(p.parentCode!!)}) t)")
		}
		appendLine()
		for (rp in rps) {
			appendLine(
				"INSERT INTO lmn_sys_role_permission (role_id, permission_id, create_time, create_by, create_name) " +
					"SELECT r.id, p.id, CURRENT_TIMESTAMP, 'SYSTEM', '快照还原' " +
					"FROM lmn_sys_role r, lmn_sys_permission p " +
					"WHERE r.code = ${sqlStr(rp.roleCode)} AND p.code = ${sqlStr(rp.permCode)};",
			)
		}
		appendLine()
		appendLine("COMMIT;")
	}
}

private fun sqlLiteral(rs: ResultSet, index: Int): String {
	val typ = rs.metaData.getColumnType(index)
	if (rs.getObject(index) == null) return "NULL"
	return when (typ) {
		Types.TINYINT, Types.SMALLINT, Types.INTEGER, Types.BIGINT -> rs.getLong(index).toString()
		Types.BOOLEAN, Types.BIT -> if (rs.getBoolean(index)) "1" else "0"
		Types.TIMESTAMP, Types.TIMESTAMP_WITH_TIMEZONE -> "CURRENT_TIMESTAMP"
		else -> sqlStr(rs.getString(index))
	}
}

private fun sqlStr(value: String?): String {
	if (value == null) return "NULL"
	return "'" + value.replace("\\", "\\\\").replace("'", "''") + "'"
}

/**
 * 执行还原脚本：字符串感知按分号切句（布局 JSON / 密码哈希内可含 `;`、`$`）。
 * 与 [splitSql] 一致；过滤 START TRANSACTION / COMMIT（调用方 autoCommit）。
 */
internal fun runSqlScript(conn: Connection, script: String) {
	val parts = splitSql(script.trimStart('\uFEFF'))
		.filter { !it.equals("START TRANSACTION", ignoreCase = true) && !it.equals("COMMIT", ignoreCase = true) }
	conn.createStatement().use { st ->
		for (sql in parts) {
			st.execute(sql)
		}
	}
}
