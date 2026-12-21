package com.ljq.nursing.seed

import java.io.File
import java.sql.Connection
import java.sql.ResultSet
import java.sql.Types
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 平台配置基线：覆盖 nursys-plat「布局维护 / 护理计划 / 交班配置 / 数据维护」
 * （排除科室维护、登录记录；组织与临床运行时走 HIS / 业务快照）。
 *
 * ```
 * gradlew exportPlatBaseline
 * gradlew restorePlatBaseline
 * ```
 *
 * `createSheetTables` 重建 DDL 后强制全量覆盖本基线表。
 */
fun mainExportPlatBaseline() {
	val dir = resolveRestoreDir()
	SeedDb.open(PlatBaseline::class.java).use { conn ->
		exportPlatBaseline(conn, dir)
	}
}

fun mainRestorePlatBaseline() {
	val dir = resolveRestoreDir()
	SeedDb.open(PlatBaseline::class.java).use { conn ->
		// 与 createSheetTables 一致用自动提交：内置种子（文书/护理计划）自管事务，避免嵌套 commit 提前落盘
		conn.autoCommit = true
		restorePlatBaseline(conn, dir)
		println("已从 ${dir.absolutePath} 还原平台基线")
	}
}

private object PlatBaseline

private val TS: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

/** 简单整表 DELETE+INSERT 的基线文件（父表在前）。 */
private data class SimpleDump(
	val fileName: String,
	val table: String,
	val orderBy: String,
	/** 导出时跳过的列（如自增 id，还原靠业务唯一键）。空=全列。 */
	val skipColumns: Set<String> = emptySet(),
)

private val SIMPLE_DUMPS: List<SimpleDump> = listOf(
	SimpleDump("lmn_ui_layout.sql", "lmn_ui_layout", "layout_type, scope, ward_code, code"),
	SimpleDump("lmn_vital_day_item.sql", "lmn_vital_day_item", "sort_order, code", skipColumns = setOf("id")),
	SimpleDump("lmn_vital_sign_item.sql", "lmn_vital_sign_item", "sort_order, code", skipColumns = setOf("id")),
	SimpleDump("lmn_care_tpl.sql", "lmn_care_tpl", "sort_no, code"),
	SimpleDump("lmn_care_tpl_item.sql", "lmn_care_tpl_item", "tpl_code, sort_no, item_code"),
	SimpleDump("lmn_care_rule.sql", "lmn_care_rule", "priority DESC, code"),
	SimpleDump("lmn_hand_shift_tpl.sql", "lmn_hand_shift_tpl", "scope, ward_code, sort_order, code"),
	SimpleDump(
		"lmn_hand_patient_model.sql",
		"lmn_hand_patient_model",
		"sort_order, code",
	),
	SimpleDump(
		"lmn_hand_patient_model_rule.sql",
		"lmn_hand_patient_model_rule",
		"ward_code, priority, id",
	),
	SimpleDump("lmn_sheet.sql", "lmn_sheet", "category, sort_order, code"),
	SimpleDump("lmn_sheet_item.sql", "lmn_sheet_item", "sheet_code, sort_order, code"),
	SimpleDump(
		"lmn_sheet_item_option.sql",
		"lmn_sheet_item_option",
		"sheet_code, item_code, sort_order, value",
		skipColumns = setOf("id"),
	),
	SimpleDump(
		"lmn_bedside_flow_step.sql",
		"lmn_bedside_flow_step",
		"category, flow_version, sort_no, action",
	),
	SimpleDump(
		"lmn_blood_flow_step.sql",
		"lmn_blood_flow_step",
		"category, flow_version, sort_no, action",
	),
	SimpleDump("lmn_qc_kpi_indicator.sql", "lmn_qc_kpi_indicator", "sort_order, code"),
	SimpleDump(
		"lmn_qc_kpi_target.sql",
		"lmn_qc_kpi_target",
		"indicator_code, ward_code",
		skipColumns = setOf("id"),
	),
	SimpleDump(
		"lmn_app_release.sql",
		"lmn_app_release",
		"app_id, platform, version_code",
		skipColumns = setOf("id"),
	),
)

/** 还原顺序：先清依赖子表，再灌父→子。 */
private val RESTORE_DELETE_ORDER: List<String> = listOf(
	"lmn_sheet_item_option",
	"lmn_sheet_item",
	"lmn_sheet",
	"lmn_care_rule",
	"lmn_care_tpl_item",
	"lmn_care_tpl",
	"lmn_hand_patient_model_rule",
	"lmn_hand_patient_model",
	"lmn_hand_shift_tpl",
	"lmn_ui_layout",
	"lmn_vital_day_item",
	"lmn_vital_sign_item",
	"lmn_qc_kpi_target",
	"lmn_qc_kpi_indicator",
	"lmn_app_release",
	"lmn_bedside_flow_step",
	"lmn_blood_flow_step",
)

internal fun exportPlatBaseline(conn: Connection, dir: File = resolveRestoreDir()) {
	dir.mkdirs()
	File(dir, "lmn_sys_metadata.sql").writeText(exportMetadataSql(conn), Charsets.UTF_8)
	File(dir, "lmn_sys_config.sql").writeText(exportSysConfigSql(conn), Charsets.UTF_8)
	File(dir, "lmn_sys_rbac.sql").writeText(exportRbacSql(conn), Charsets.UTF_8)
	File(dir, "lmn_sys_user_plat.sql").writeText(exportPlatUsersSql(conn), Charsets.UTF_8)
	var n = 4
	for (dump in SIMPLE_DUMPS) {
		if (!platTableExists(conn, dump.table)) {
			println("跳过导出 ${dump.table}（表不存在）")
			continue
		}
		File(dir, dump.fileName).writeText(
			exportSimpleTableSql(conn, dump.table, dump.orderBy, dump.skipColumns),
			Charsets.UTF_8,
		)
		n++
		println("已导出 ${dump.fileName}")
	}
	println("已导出平台基线 $n 个脚本 → ${dir.absolutePath}")
}

/**
 * 全量覆盖平台基线表。SQL 文件优先；文书/护理计划若尚无导出文件则走内置种子。
 * 不碰科室、登录记录、临床账号与 HIS/运行时业务表。
 */
internal fun restorePlatBaseline(conn: Connection, dir: File = resolveRestoreDir()) {
	require(File(dir, "lmn_sys_metadata.sql").isFile) {
		"缺少 ${File(dir, "lmn_sys_metadata.sql").absolutePath}，请先 gradlew exportPlatBaseline"
	}
	require(File(dir, "lmn_sys_rbac.sql").isFile) {
		"缺少 ${File(dir, "lmn_sys_rbac.sql").absolutePath}，请先 gradlew exportPlatBaseline"
	}

	println("== restorePlatBaseline：元数据 / 系统配置 / RBAC ==")
	restoreBaseline(conn, dir)

	val platUserFile = File(dir, "lmn_sys_user_plat.sql")
	if (platUserFile.isFile && platTableExists(conn, "lmn_sys_user")) {
		println("== 平台账号 ==")
		conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=0") }
		try {
			runSqlScript(conn, platUserFile.readText(Charsets.UTF_8))
		} finally {
			conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=1") }
		}
	} else {
		println("无 lmn_sys_user_plat.sql，跳过平台账号还原（仅保留 ensureReservedAdmin）")
	}

	conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=0") }
	try {
		for (table in RESTORE_DELETE_ORDER) {
			val dump = SIMPLE_DUMPS.find { it.table == table } ?: continue
			val file = File(dir, dump.fileName)
			if (!file.isFile || !platTableExists(conn, table)) continue
			conn.createStatement().use { st -> st.execute("DELETE FROM `$table`") }
		}
		// 灌入顺序与 SIMPLE_DUMPS 一致（父先于子）
		for (dump in SIMPLE_DUMPS) {
			val file = File(dir, dump.fileName)
			if (!file.isFile) continue
			if (!platTableExists(conn, dump.table)) {
				println("还原跳过 ${dump.table}：表不存在")
				continue
			}
			runSqlScript(conn, file.readText(Charsets.UTF_8))
			println("已还原 ${dump.fileName}")
		}
	} finally {
		conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=1") }
	}

	seedMissingPlatModules(conn, dir)
	patchUserAccountRealms(conn)
	verifyPlatBaseline(conn)
}

/** createSheetTables：DDL 后强制灌平台基线（不再依赖 config-snapshot 半旧半新）。 */
internal fun restorePlatBaselineAfterRebuild(conn: Connection) {
	restorePlatBaseline(conn, resolveRestoreDir())
}

private fun seedMissingPlatModules(conn: Connection, dir: File) {
	fun n(table: String) = if (!platTableExists(conn, table)) 0 else platCount(conn, table)

	if (n("lmn_sheet") == 0) {
		println("文书模板为空且无/未灌 SQL，补种 seedNhcNursingSheets + QC 文书…")
		seedNhcNursingSheets(conn)
		upsertQcCheckSheets(conn)
	}
	if (n("lmn_care_tpl") == 0 || n("lmn_care_rule") == 0) {
		println("护理模板/规则为空且无/未灌 SQL，补种 seedCareRules…")
		seedCareRules(conn)
	}
	if (n("lmn_ui_layout") == 0) {
		println("布局为空，补种 QC_HOME / DASH_APP 默认…")
		seedUiLayoutDefaults(conn, PlatBaseline::class.java)
	}
	if (!File(dir, "lmn_vital_day_item.sql").isFile || n("lmn_vital_day_item") == 0) {
		// DDL 已可能插入；仅在全空时由调用方 ensureVitalDayItems 补齐
	}
	if (!File(dir, "lmn_vital_sign_item.sql").isFile || n("lmn_vital_sign_item") == 0) {
		// DDL 已可能插入；仅在全空时由调用方 ensureVitalSignItems 补齐
	}
}

private fun verifyPlatBaseline(conn: Connection) {
	fun n(table: String) = if (!platTableExists(conn, table)) -1 else platCount(conn, table)
	val meta = n("lmn_sys_metadata")
	val cfg = n("lmn_sys_config")
	val role = n("lmn_sys_role")
	val perm = n("lmn_sys_permission")
	val sheet = n("lmn_sheet")
	val careTpl = n("lmn_care_tpl")
	val careRule = n("lmn_care_rule")
	val layout = n("lmn_ui_layout")
	val phase = n("lmn_bedside_flow_step")
	val bloodFlow = n("lmn_blood_flow_step")
	println(
		"平台基线核对：metadata=$meta config=$cfg role=$role perm=$perm " +
			"sheet=$sheet care_tpl=$careTpl care_rule=$careRule layout=$layout " +
			"bedside_flow_step=$phase blood_flow_step=$bloodFlow",
	)
	val missing = buildList {
		if (meta <= 0) add("元数据")
		if (cfg <= 0) add("系统配置")
		if (role <= 0) add("角色")
		if (perm <= 0) add("权限")
		if (sheet <= 0) add("文书")
		if (careTpl <= 0 || careRule <= 0) add("护理计划")
		if (phase <= 0) add("床旁流程步骤")
		if (bloodFlow <= 0) add("输血流程步骤")
	}
	if (missing.isNotEmpty()) {
		error("平台基线仍缺：${missing.joinToString("、")}。请检查 restore/ 或先在有数库上 exportPlatBaseline")
	}
}

private fun exportSimpleTableSql(
	conn: Connection,
	table: String,
	orderBy: String,
	skipColumns: Set<String>,
): String {
	val allCols = columnNames(conn, table)
	val cols = allCols.filter { it !in skipColumns }
	check(cols.isNotEmpty()) { "$table 无导出列" }
	val rows = ArrayList<String>()
	conn.createStatement().use { st ->
		st.executeQuery(
			"SELECT ${cols.joinToString(",") { "`$it`" }} FROM `$table` ORDER BY $orderBy",
		).use { rs ->
			while (rs.next()) {
				rows += "(" + cols.indices.joinToString(", ") { i -> platSqlLiteral(rs, i + 1) } + ")"
			}
		}
	}
	return buildString {
		appendLine("-- =============================================================================")
		appendLine("-- 还原：$table（${LocalDateTime.now().format(TS)}，共 ${rows.size} 行）")
		appendLine("-- =============================================================================")
		appendLine("SET NAMES utf8mb4;")
		appendLine("SET time_zone = '+08:00';")
		appendLine()
		appendLine("START TRANSACTION;")
		appendLine()
		appendLine("DELETE FROM `$table`;")
		appendLine()
		if (rows.isNotEmpty()) {
			appendLine("INSERT INTO `$table` (${cols.joinToString(", ") { "`$it`" }}) VALUES")
			rows.forEachIndexed { idx, row ->
				append(row)
				appendLine(if (idx == rows.lastIndex) ";" else ",")
			}
			appendLine()
		}
		appendLine("COMMIT;")
	}
}

/**
 * 仅 PLAT / reserved 账号 + 其角色与 scope（按工号/角色编码，不绑自增 id）。
 * 临床/质控账号由 HIS 或各端维护，不进平台基线。
 */
private fun exportPlatUsersSql(conn: Connection): String {
	if (!platTableExists(conn, "lmn_sys_user")) {
		return "-- lmn_sys_user 不存在\nSET NAMES utf8mb4;\n"
	}
	data class User(
		val empNo: String,
		val name: String,
		val passwordHash: String,
		val status: Int,
		val reserved: Int,
		val phone: String?,
		val jobTitle: String?,
		val email: String?,
		val avatar: String?,
		val accountRealm: String,
		val source: String,
	)
	val users = ArrayList<User>()
	conn.createStatement().use { st ->
		st.executeQuery(
			"""
			SELECT emp_no, name, password_hash, status, reserved, phone, job_title, email, avatar,
			       account_realm, source
			FROM lmn_sys_user
			WHERE reserved = 1 OR account_realm = 'PLAT'
			ORDER BY reserved DESC, emp_no
			""".trimIndent(),
		).use { rs ->
			while (rs.next()) {
				users += User(
					rs.getString("emp_no"),
					rs.getString("name"),
					rs.getString("password_hash"),
					rs.getInt("status"),
					rs.getInt("reserved"),
					rs.getString("phone"),
					rs.getString("job_title"),
					rs.getString("email"),
					rs.getString("avatar"),
					rs.getString("account_realm"),
					rs.getString("source"),
				)
			}
		}
	}
	val roles = ArrayList<Pair<String, String>>()
	if (platTableExists(conn, "lmn_sys_user_role") && platTableExists(conn, "lmn_sys_role")) {
		conn.createStatement().use { st ->
			st.executeQuery(
				"""
				SELECT u.emp_no, r.code
				FROM lmn_sys_user_role ur
				INNER JOIN lmn_sys_user u ON u.id = ur.user_id
				INNER JOIN lmn_sys_role r ON r.id = ur.role_id
				WHERE u.reserved = 1 OR u.account_realm = 'PLAT'
				ORDER BY u.emp_no, r.code
				""".trimIndent(),
			).use { rs ->
				while (rs.next()) roles += rs.getString(1) to rs.getString(2)
			}
		}
	}
	val scopes = ArrayList<Triple<String, String, String>>()
	if (platTableExists(conn, "lmn_sys_user_scope")) {
		conn.createStatement().use { st ->
			st.executeQuery(
				"""
				SELECT u.emp_no, s.scope_type, s.scope_code
				FROM lmn_sys_user_scope s
				INNER JOIN lmn_sys_user u ON u.id = s.user_id
				WHERE u.reserved = 1 OR u.account_realm = 'PLAT'
				ORDER BY u.emp_no, s.scope_type, s.scope_code
				""".trimIndent(),
			).use { rs ->
				while (rs.next()) {
					scopes += Triple(rs.getString(1), rs.getString(2), rs.getString(3))
				}
			}
		}
	}
	return buildString {
		appendLine("-- =============================================================================")
		appendLine("-- 还原：平台账号 PLAT/reserved（${LocalDateTime.now().format(TS)}）")
		appendLine("-- user=${users.size} role_link=${roles.size} scope=${scopes.size}")
		appendLine("-- default_dept_id 固定 NULL（科室不进平台基线）")
		appendLine("-- =============================================================================")
		appendLine("SET NAMES utf8mb4;")
		appendLine("SET time_zone = '+08:00';")
		appendLine()
		appendLine("START TRANSACTION;")
		appendLine()
		appendLine(
			"""
			DELETE s FROM lmn_sys_user_scope s
			INNER JOIN lmn_sys_user u ON u.id = s.user_id
			WHERE u.reserved = 1 OR u.account_realm = 'PLAT';
			""".trimIndent(),
		)
		appendLine(
			"""
			DELETE ur FROM lmn_sys_user_role ur
			INNER JOIN lmn_sys_user u ON u.id = ur.user_id
			WHERE u.reserved = 1 OR u.account_realm = 'PLAT';
			""".trimIndent(),
		)
		appendLine("DELETE FROM lmn_sys_user WHERE reserved = 1 OR account_realm = 'PLAT';")
		appendLine()
		for (u in users) {
			append("INSERT INTO lmn_sys_user (")
			append("emp_no, name, password_hash, status, reserved, phone, job_title, email, avatar, ")
			append("default_dept_id, account_realm, source, create_time, create_by, create_name")
			append(") VALUES (")
			append(platSqlStr(u.empNo)).append(", ")
			append(platSqlStr(u.name)).append(", ")
			append(platSqlStr(u.passwordHash)).append(", ")
			append(u.status).append(", ")
			append(u.reserved).append(", ")
			append(platSqlStr(u.phone)).append(", ")
			append(platSqlStr(u.jobTitle)).append(", ")
			append(platSqlStr(u.email)).append(", ")
			append(platSqlStr(u.avatar)).append(", ")
			append("NULL, ")
			append(platSqlStr(u.accountRealm)).append(", ")
			append(platSqlStr(u.source)).append(", ")
			append("CURRENT_TIMESTAMP, 'SYSTEM', '平台基线');\n")
		}
		appendLine()
		for ((emp, role) in roles) {
			appendLine(
				"INSERT INTO lmn_sys_user_role (user_id, role_id, create_time, create_by, create_name) " +
					"SELECT u.id, r.id, CURRENT_TIMESTAMP, 'SYSTEM', '平台基线' " +
					"FROM lmn_sys_user u, lmn_sys_role r " +
					"WHERE u.emp_no = ${platSqlStr(emp)} AND r.code = ${platSqlStr(role)};",
			)
		}
		appendLine()
		for ((emp, type, code) in scopes) {
			appendLine(
				"INSERT INTO lmn_sys_user_scope (user_id, scope_type, scope_code, create_time, create_by, create_name) " +
					"SELECT u.id, ${platSqlStr(type)}, ${platSqlStr(code)}, CURRENT_TIMESTAMP, 'SYSTEM', '平台基线' " +
					"FROM lmn_sys_user u WHERE u.emp_no = ${platSqlStr(emp)};",
			)
		}
		appendLine()
		appendLine("COMMIT;")
	}
}

private fun columnNames(conn: Connection, table: String): List<String> {
	val out = ArrayList<String>()
	conn.prepareStatement(
		"""
		SELECT COLUMN_NAME FROM information_schema.COLUMNS
		WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?
		ORDER BY ORDINAL_POSITION
		""".trimIndent(),
	).use { ps ->
		ps.setString(1, table)
		ps.executeQuery().use { rs ->
			while (rs.next()) out += rs.getString(1)
		}
	}
	return out
}

private fun platTableExists(conn: Connection, table: String): Boolean {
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

private fun platCount(conn: Connection, table: String): Int {
	conn.createStatement().use { st ->
		st.executeQuery("SELECT COUNT(1) FROM `$table`").use { rs ->
			rs.next()
			return rs.getInt(1)
		}
	}
}

private fun platSqlLiteral(rs: ResultSet, index: Int): String {
	val typ = rs.metaData.getColumnType(index)
	if (rs.getObject(index) == null) return "NULL"
	return when (typ) {
		Types.TINYINT, Types.SMALLINT, Types.INTEGER, Types.BIGINT -> rs.getLong(index).toString()
		Types.BOOLEAN, Types.BIT -> if (rs.getBoolean(index)) "1" else "0"
		Types.DECIMAL, Types.NUMERIC, Types.FLOAT, Types.DOUBLE, Types.REAL -> {
			val s = rs.getBigDecimal(index)?.stripTrailingZeros()?.toPlainString()
				?: rs.getString(index)
			s
		}
		Types.TIMESTAMP, Types.TIMESTAMP_WITH_TIMEZONE, Types.DATE, Types.TIME -> {
			val ts = rs.getTimestamp(index)
			if (ts == null) "NULL"
			else platSqlStr(ts.toLocalDateTime().format(TS))
		}
		else -> platSqlStr(rs.getString(index))
	}
}

private fun platSqlStr(value: String?): String {
	if (value == null) return "NULL"
	return "'" + value.replace("\\", "\\\\").replace("'", "''") + "'"
}
