package com.ljq.nursing.seed

import com.ljq.nursing.security.ReservedAdmin
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import java.sql.Connection
import java.sql.DriverManager
import java.sql.Timestamp
import java.time.Instant
import java.util.Properties

/**
 * 按 MySQL 语法重建文书表、职工权限表、病人表与交班表（开发阶段先删后建）。
 * 运行：gradlew createSheetTables（源码在 src/seed，不进业务包）
 * 重建后强制 `restorePlatBaseline`（平台配置）；默认不写回业务数据。
 * 需要保留重建前业务时再设 `NURSING_RESTORE_BUSINESS=1`（先导出再写回 `build/business-snapshot`）。
 * 部署可用 OceanBase MySQL 模式（jdbc:mysql://…）。
 */
fun main() {
	val props = loadDbProperties()
	val url = props.getProperty("spring.datasource.url")
	val user = props.getProperty("spring.datasource.username")
	val password = props.getProperty("spring.datasource.password").orEmpty()
	val driver = props.getProperty("spring.datasource.driver-class-name")
	require(url.lowercase().startsWith("jdbc:mysql:")) {
		"仅支持 jdbc:mysql:（含 OceanBase MySQL 模式），当前：$url"
	}
	Class.forName(driver)

	DriverManager.getConnection(url, user, password).use { conn ->
		if (System.getenv("NURSING_DB_QUERY_ONLY") == "1") {
			val rows = dumpUsers(conn) + dumpTableNames(conn)
			java.io.File("build/sys-user-rows.txt").apply {
				parentFile.mkdirs()
				writeText(rows, Charsets.UTF_8)
			}
			println(rows)
			return
		}
		conn.autoCommit = true
		val businessDir = java.io.File("build/business-snapshot")
		val restoreBusiness = System.getenv("NURSING_RESTORE_BUSINESS") == "1"
		// 仍导出配置快照便于排障；写回改走 restore/ 平台基线，避免半旧半新
		val snapshotDir = java.io.File("build/config-snapshot")
		val backed = ConfigSnapshot.export(conn, snapshotDir)
		println("配置备份（仅存档）$backed 张表 → ${snapshotDir.absolutePath}")
		if (restoreBusiness) {
			val businessBacked = BusinessSnapshot.export(conn, businessDir)
			println("业务备份 $businessBacked 张表 → ${businessDir.absolutePath}")
		} else {
			println("默认不包含业务（未设 NURSING_RESTORE_BUSINESS=1）；重建后业务表为空，仅平台基线")
		}
		conn.createStatement().use { stmt ->
			for (scriptName in listOf(
				"sheet-schema",
				"sys-schema",
				"patient-schema",
				"hand-schema",
				"med-team-schema",
				"care-schema",
				"critical-schema",
				"his-schema",
				"vital-schema",
				"bed-layout-schema",
				"upload-schema",
				"qc-schema",
				"bedside-work-schema",
				"transfusion-schema",
				"surgery-schema",
			)) {
				val sql = CreateSheetTables::class.java
					.getResource("/db/${scriptName}-mysql.sql")!!
					.readText(Charsets.UTF_8)
				for (statement in splitSql(sql)) {
					try {
						stmt.execute(statement)
					} catch (ex: Exception) {
						error("执行 $scriptName 失败: ${ex.message}\n语句: ${statement.take(400)}")
					}
				}
				if (scriptName == "bed-layout-schema") {
					seedUiLayoutDefaults(conn, CreateSheetTables::class.java)
				}
			}
			ProcedureInstaller.installAll(conn, CreateSheetTables::class.java)
		}
		restorePlatBaselineAfterRebuild(conn)
		ensureVitalDayItems(conn)
		ensureVitalSignItems(conn)
		ensureReservedAdmin(conn)
		if (restoreBusiness) {
			BusinessSnapshot.restore(conn, businessDir)
			println("业务数据已从 ${businessDir.absolutePath} 写回")
		}
		val users = dumpUsers(conn)
		java.io.File("build/sys-user-rows.txt").apply {
			parentFile.mkdirs()
			writeText(users, Charsets.UTF_8)
		}
		val dump = dumpComments(conn)
		java.io.File("build/sheet-comments-check.txt").apply {
			parentFile.mkdirs()
			writeText(dump, Charsets.UTF_8)
		}
		println("已按 MySQL 语法重建 sheet / sys / patient / hand / med-team / care / his / vital / upload / qc 表与过程")
		println("平台基线已从 restore/ 全量覆盖（布局 / 护理计划 / 交班配置 / 数据维护）")
		println("超管 ${ReservedAdmin.EMP_NO} 已确保存在")
		println("注释核对已写入 build/sheet-comments-check.txt")
	}
}

/**
 * 快照未带日项目、或旧快照缺 chart_key/mapping 时，灌入与 vital-schema 一致的缺省行。
 * 已有完整 mapping 的院配不动。
 */
private fun ensureVitalDayItems(conn: Connection) {
	val needsSeed = conn.prepareStatement(
		"""
		SELECT
			(SELECT COUNT(1) FROM lmn_vital_day_item) AS total,
			(SELECT COUNT(1) FROM lmn_vital_day_item
			 WHERE source = 'IO_SHEET' AND NULLIF(TRIM(mapping), '') IS NOT NULL) AS mapped
		""".trimIndent(),
	).use { ps ->
		ps.executeQuery().use { rs ->
			rs.next()
			val total = rs.getInt("total")
			val mapped = rs.getInt("mapped")
			total == 0 || mapped == 0
		}
	}
	if (!needsSeed) return
	conn.createStatement().use { it.execute("DELETE FROM lmn_vital_day_item") }
	data class SeedRow(
		val code: String,
		val name: String,
		val widget: String,
		val source: String,
		val chartKey: String?,
		val mapping: String?,
		val unit: String?,
		val valueMin: java.math.BigDecimal?,
		val valueMax: java.math.BigDecimal?,
		val span: String,
		val sortOrder: Int,
		val suggestOptions: String?,
	)
	fun bd(v: String) = java.math.BigDecimal(v)
	val rows = listOf(
		SeedRow("intake", "总入量", "NUMBER", "IO_SHEET", "intake", "io_total_in", "ml", bd("0"), bd("20000"), "HALF", 10, null),
		SeedRow("output", "总出量", "NUMBER", "IO_SHEET", "output", "io_total_out", "ml", bd("0"), bd("20000"), "HALF", 20, null),
		SeedRow("urine", "尿量", "NUMBER", "IO_SHEET", "urine", "io_urine", "ml", bd("0"), bd("20000"), "HALF", 30, null),
		SeedRow("stool", "大便", "SUGGEST", "IO_SHEET", "stool", "io_stool", null, null, null, "FULL", 40, """["※","*","E/0","E/1","E/2","0","1","2","3"]"""),
		SeedRow("drainage", "引流量", "NUMBER", "IO_SHEET", "drainage", "io_drainage", "ml", bd("0"), bd("20000"), "HALF", 50, null),
		SeedRow("height", "身高", "NUMBER", "HAND", "height", null, "cm", bd("0"), bd("250"), "HALF", 60, null),
		SeedRow("weight", "体重", "NUMBER", "HAND", "weight", null, "kg", bd("0"), bd("500"), "HALF", 70, null),
		SeedRow("allergy", "过敏药", "TEXT", "ALLERGY", "allergy", null, null, null, null, "FULL", 80, null),
	)
	val sql = """
		INSERT INTO lmn_vital_day_item (
			code, name, widget, source, chart_key, mapping, unit, value_min, value_max, span, sort_order, enabled, suggest_options,
			create_time, create_by, create_name
		) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化')
	""".trimIndent()
	conn.prepareStatement(sql).use { ps ->
		for (r in rows) {
			ps.setString(1, r.code)
			ps.setString(2, r.name)
			ps.setString(3, r.widget)
			ps.setString(4, r.source)
			ps.setString(5, r.chartKey)
			ps.setString(6, r.mapping)
			ps.setString(7, r.unit)
			ps.setBigDecimal(8, r.valueMin)
			ps.setBigDecimal(9, r.valueMax)
			ps.setString(10, r.span)
			ps.setInt(11, r.sortOrder)
			ps.setString(12, r.suggestOptions)
			ps.addBatch()
		}
		ps.executeBatch()
	}
	println("已补插缺省日项目配置 lmn_vital_day_item")
}

/**
 * 快照未带时点体征配置时，灌入与 vital-schema 一致的缺省行。
 */
private fun ensureVitalSignItems(conn: Connection) {
	val total = conn.prepareStatement("SELECT COUNT(1) FROM lmn_vital_sign_item").use { ps ->
		ps.executeQuery().use { rs ->
			rs.next()
			rs.getInt(1)
		}
	}
	if (total > 0) return
	data class SeedRow(
		val code: String,
		val name: String,
		val kind: String,
		val unit: String?,
		val valueMin: java.math.BigDecimal?,
		val valueMax: java.math.BigDecimal?,
		val sortOrder: Int,
	)
	fun bd(v: String) = java.math.BigDecimal(v)
	val rows = listOf(
		SeedRow("temp", "体温", "CHART", "℃", bd("25"), bd("47"), 10),
		SeedRow("pulse", "脉搏", "CHART", "次/分", bd("10"), bd("300"), 20),
		SeedRow("hr", "心率", "CHART", "次/分", bd("10"), bd("300"), 30),
		SeedRow("resp", "呼吸", "CHART", "次/分", bd("0"), bd("120"), 40),
		SeedRow("bp", "血压", "CHART", "mmHg", bd("0"), bd("300"), 50),
		SeedRow("pain", "疼痛", "CHART", "分", bd("0"), bd("10"), 60),
	)
	val sql = """
		INSERT INTO lmn_vital_sign_item (
			code, name, kind, unit, value_min, value_max, sort_order, enabled,
			create_time, create_by, create_name
		) VALUES (?, ?, ?, ?, ?, ?, ?, 1, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化')
	""".trimIndent()
	conn.prepareStatement(sql).use { ps ->
		for (r in rows) {
			ps.setString(1, r.code)
			ps.setString(2, r.name)
			ps.setString(3, r.kind)
			ps.setString(4, r.unit)
			ps.setBigDecimal(5, r.valueMin)
			ps.setBigDecimal(6, r.valueMax)
			ps.setInt(7, r.sortOrder)
			ps.addBatch()
		}
		ps.executeBatch()
	}
	println("已补插缺省时点体征配置 lmn_vital_sign_item")
}

private object CreateSheetTables

/** 仅建表种子使用；业务登录校验走哈希，不要再读这个常量做比对。 */
private const val BOOTSTRAP_ADMIN_PASSWORD = "Admin@0315"

private fun dumpUsers(conn: Connection): String {
	val out = StringBuilder()
	out.appendLine("=== SYS_USER ===")
	conn.createStatement().use { stmt ->
		stmt.executeQuery(
			"""
			SELECT id, emp_no, name, status, reserved
			FROM lmn_sys_user
			ORDER BY id
			""".trimIndent(),
		).use { rs ->
			var n = 0
			while (rs.next()) {
				n++
				out.appendLine(
					"id=${rs.getLong(1)} emp_no=${rs.getString(2)} name=${rs.getString(3)} status=${rs.getInt(4)} reserved=${rs.getInt(5)}",
				)
			}
			if (n == 0) out.appendLine("(empty)")
		}
		stmt.executeQuery(
			"""
			SELECT u.emp_no, r.code
			FROM lmn_sys_user_role ur
			JOIN lmn_sys_user u ON u.id = ur.user_id
			JOIN lmn_sys_role r ON r.id = ur.role_id
			""".trimIndent(),
		).use { rs ->
			out.appendLine("=== lmn_sys_user_role ===")
			var n = 0
			while (rs.next()) {
				n++
				out.appendLine("emp_no=${rs.getString(1)} role=${rs.getString(2)}")
			}
			if (n == 0) out.appendLine("(empty)")
		}
	}
	return out.toString()
}

private fun dumpTableNames(conn: Connection): String {
	val out = StringBuilder()
	out.appendLine("=== TABLES ===")
	conn.createStatement().use { stmt ->
		stmt.executeQuery(
			"""
			SELECT TABLE_NAME FROM information_schema.TABLES
			WHERE TABLE_SCHEMA = DATABASE()
			ORDER BY TABLE_NAME
			""".trimIndent(),
		).use { rs ->
			while (rs.next()) out.appendLine(rs.getString(1))
		}
	}
	return out.toString()
}

private fun reservedAdminExists(conn: Connection): Boolean {
	conn.prepareStatement("SELECT COUNT(1) FROM lmn_sys_user WHERE emp_no = ?").use { ps ->
		ps.setString(1, ReservedAdmin.EMP_NO)
		ps.executeQuery().use { rs -> return rs.next() && rs.getInt(1) > 0 }
	}
}

/** 删除除内置超管外的全部账号（角色/范围/刷新令牌随 FK CASCADE）。 */
/** 确保超管存在，并重置为当前种子口令哈希。 */
private fun ensureReservedAdmin(conn: Connection) {
	val hash = BCryptPasswordEncoder().encode(BOOTSTRAP_ADMIN_PASSWORD)!!
	val now = Timestamp.from(Instant.now())
	if (reservedAdminExists(conn)) {
		conn.prepareStatement(
			"""
			UPDATE lmn_sys_user
			SET name = ?, password_hash = ?, status = 1, reserved = 1,
				update_time = ?, update_by = ?, update_name = ?
			WHERE emp_no = ?
			""".trimIndent(),
		).use { ps ->
			ps.setString(1, ReservedAdmin.DISPLAY_NAME)
			ps.setString(2, hash)
			ps.setTimestamp(3, now)
			ps.setString(4, "SYSTEM")
			ps.setString(5, "系统初始化")
			ps.setString(6, ReservedAdmin.EMP_NO)
			ps.executeUpdate()
		}
	} else {
		seedReservedAdmin(conn, hash, now)
	}
	conn.createStatement().use { stmt ->
		stmt.execute(
			"""
			INSERT IGNORE INTO lmn_sys_user_role (user_id, role_id, create_time, create_by, create_name)
			SELECT u.id, r.id, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'
			FROM lmn_sys_user u, lmn_sys_role r
			WHERE u.emp_no = '${ReservedAdmin.EMP_NO}' AND r.code = 'ADMIN'
			""".trimIndent(),
		)
	}
}

private fun seedReservedAdmin(conn: Connection, hash: String, now: Timestamp) {
	conn.prepareStatement(
		"""
		INSERT INTO lmn_sys_user (
			emp_no, name, password_hash, status, reserved, account_realm, source,
			create_time, create_by, create_name
		) VALUES (?, ?, ?, 1, 1, 'PLAT', 'LOCAL', ?, ?, ?)
		""".trimIndent(),
	).use { ps ->
		ps.setString(1, ReservedAdmin.EMP_NO)
		ps.setString(2, ReservedAdmin.DISPLAY_NAME)
		ps.setString(3, hash)
		ps.setTimestamp(4, now)
		ps.setString(5, ReservedAdmin.EMP_NO)
		ps.setString(6, ReservedAdmin.DISPLAY_NAME)
		ps.executeUpdate()
	}
	conn.createStatement().use { stmt ->
		stmt.execute(
			"""
			INSERT INTO lmn_sys_user_role (user_id, role_id, create_time, create_by, create_name)
			SELECT u.id, r.id, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化'
			FROM lmn_sys_user u, lmn_sys_role r
			WHERE u.emp_no = '${ReservedAdmin.EMP_NO}' AND r.code = 'ADMIN'
			""".trimIndent(),
		)
	}
}

private fun loadDbProperties(): Properties {
	val base = Properties()
	CreateSheetTables::class.java.getResourceAsStream("/application.properties")!!.use { base.load(it) }
	val profile = base.getProperty("spring.profiles.active")?.trim().orEmpty()
	if (profile.isNotEmpty()) {
		val overlay = "/application-$profile.properties"
		val stream = CreateSheetTables::class.java.getResourceAsStream(overlay)
			?: error("找不到 $overlay")
		stream.use { base.load(it) }
	}
	return base
}

private fun dumpComments(conn: Connection): String {
	val out = StringBuilder()
	out.appendLine("=== INFORMATION_SCHEMA.COLUMNS ===")
	conn.createStatement().use { stmt ->
		stmt.executeQuery(
			"""
			SELECT TABLE_NAME, COLUMN_NAME, COLUMN_COMMENT
			FROM INFORMATION_SCHEMA.COLUMNS
			WHERE TABLE_SCHEMA = DATABASE()
			  AND (TABLE_NAME LIKE 'lmn_%' OR TABLE_NAME LIKE 'his_%')
			ORDER BY TABLE_NAME, ORDINAL_POSITION
			""".trimIndent(),
		).use { rs ->
			val meta = rs.metaData
			val cols = (1..meta.columnCount).map { meta.getColumnLabel(it) }
			var n = 0
			while (rs.next()) {
				n++
				out.appendLine(cols.joinToString(" | ") { col -> "$col=${rs.getString(col)}" })
			}
			if (n == 0) out.appendLine("(empty)")
		}
	}
	return out.toString()
}

internal fun splitSql(script: String): List<String> {
	val cleaned = script
		.lines()
		.filter { line ->
			val t = line.trim()
			t.isNotEmpty() && !t.startsWith("--")
		}
		.joinToString("\n")
	val out = ArrayList<String>()
	val buf = StringBuilder()
	var i = 0
	var inSingle = false
	while (i < cleaned.length) {
		val c = cleaned[i]
		when {
			c == '\'' -> {
				buf.append(c)
				if (inSingle && i + 1 < cleaned.length && cleaned[i + 1] == '\'') {
					buf.append('\'')
					i += 2
					continue
				}
				inSingle = !inSingle
				i++
			}
			c == ';' && !inSingle -> {
				val stmt = buf.toString().trim()
				if (stmt.isNotEmpty()) out += stmt
				buf.setLength(0)
				i++
			}
			else -> {
				buf.append(c)
				i++
			}
		}
	}
	val tail = buf.toString().trim()
	if (tail.isNotEmpty()) out += tail
	return out
}
