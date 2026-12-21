package com.ljq.nursing.seed

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import java.io.File
import java.sql.Connection
import java.sql.Date
import java.sql.Timestamp
import java.sql.Types
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64

/**
 * 可选：`NURSING_RESTORE_BUSINESS=1` 时，createSheetTables 重建前导出业务表并写回。
 * 配置表由 [ConfigSnapshot] / 平台基线负责；本对象覆盖其余 lmn_/his_ 运行时表。
 * **不含科室/病区**（`lmn_sys_dept`）：组织只认 HIS 同步，避免基线把演示科室写回。
 */
internal object BusinessSnapshot {
	private val mapper: ObjectMapper = jacksonObjectMapper()
	private val dateTimeFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
	private val dateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

	/**
	 * 与平台基线 / ConfigSnapshot 重叠的配置表：业务快照跳过，
	 * 避免 createSheetTables 在 restorePlatBaseline 之后再写回冲掉 restore/。
	 */
	private val configTables: Set<String> = setOf(
		"lmn_sys_metadata",
		"lmn_sys_config",
		"lmn_sys_role",
		"lmn_sys_permission",
		"lmn_sys_user",
		"lmn_sys_user_role",
		"lmn_sys_role_permission",
		"lmn_sys_user_scope",
		"lmn_sheet",
		"lmn_sheet_item",
		"lmn_sheet_item_option",
		"lmn_care_tpl",
		"lmn_care_tpl_item",
		"lmn_care_rule",
		"lmn_hand_shift_tpl",
		"lmn_hand_patient_model",
		"lmn_hand_patient_model_rule",
		"lmn_med_team",
		"lmn_med_team_member",
		"lmn_vital_day_item",
		"lmn_vital_sign_item",
		"lmn_ui_layout",
		"lmn_bedside_flow_step",
		"lmn_blood_flow_step",
		"lmn_qc_kpi_indicator",
		"lmn_qc_kpi_target",
		"lmn_app_release",
	)

	/** 组织树：不进业务快照，也不写回。 */
	private val orgTables: Set<String> = setOf(
		"lmn_sys_dept",
	)

	private val skipTables: Set<String> = configTables + orgTables

	fun listBusinessTables(conn: Connection): List<String> {
		val all = ArrayList<String>()
		conn.createStatement().use { st ->
			st.executeQuery(
				"""
				SELECT TABLE_NAME FROM information_schema.TABLES
				WHERE TABLE_SCHEMA = DATABASE()
				  AND (TABLE_NAME LIKE 'lmn_%' OR TABLE_NAME LIKE 'his_%')
				  AND TABLE_TYPE = 'BASE TABLE'
				ORDER BY TABLE_NAME
				""".trimIndent(),
			).use { rs ->
				while (rs.next()) all += rs.getString(1)
			}
		}
		return all.filter { it !in skipTables }
	}

	fun export(conn: Connection, dir: File): Int {
		dir.mkdirs()
		// 清掉历史误入的科室快照，避免还原时再写回
		for (name in orgTables) {
			File(dir, "$name.json").takeIf { it.isFile }?.delete()
		}
		var n = 0
		for (target in listBusinessTables(conn)) {
			val snap = readTable(conn, target)
			val file = File(dir, "$target.json")
			if (snap.rows.isEmpty() && file.isFile) {
				val prev = try {
					mapper.readTree(file).path("rows").size()
				} catch (_: Exception) {
					0
				}
				if (prev > 0) {
					println("业务快照保留已有 $target.json（$prev 行），当前表为空")
					n++
					continue
				}
			}
			file.writeText(mapper.writeValueAsString(snap), Charsets.UTF_8)
			println("已备份业务 $target.json（${snap.rows.size} 行）")
			n++
		}
		File(dir, "_manifest.txt").writeText("tables=$n\n", Charsets.UTF_8)
		return n
	}

	fun restore(conn: Connection, dir: File) {
		if (!dir.isDirectory) return
		val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".json") }?.sortedBy { it.name }
			?: return
		conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=0") }
		try {
			for (file in files.asReversed()) {
				val target = file.name.removeSuffix(".json")
				if (target in skipTables) continue
				if (!tableExists(conn, target)) continue
				conn.createStatement().use { it.execute("DELETE FROM `$target`") }
			}
			for (file in files) {
				val target = file.name.removeSuffix(".json")
				if (target in orgTables) {
					println("业务还原跳过 $target：科室/病区不进基线，走 HIS")
					continue
				}
				if (target in configTables) continue
				if (!tableExists(conn, target)) {
					println("业务还原跳过 $target：目标表不存在")
					continue
				}
				val snap = mapper.readValue(file, ConfigSnapshot.TableSnap::class.java)
				val targetCols = columnsOf(conn, target)
				val usable = snap.columns.filter { it in targetCols }
				if (usable.isEmpty()) {
					println("业务还原跳过 $target：没有可写入列")
					continue
				}
				val indexes = usable.map { snap.columns.indexOf(it) }
				val placeholders = usable.joinToString(",") { "?" }
				val colSql = usable.joinToString(",") { "`$it`" }
				val sql = "INSERT INTO `$target` ($colSql) VALUES ($placeholders)"
				conn.prepareStatement(sql).use { ps ->
					for (row in snap.rows) {
						usable.forEachIndexed { i, _ ->
							val src = indexes[i]
							val value = if (src >= 0) row.getOrNull(src) else null
							if (value == null) ps.setNull(i + 1, Types.NULL) else ps.setObject(i + 1, coerce(value))
						}
						ps.addBatch()
					}
					if (snap.rows.isNotEmpty()) ps.executeBatch()
				}
				bumpAutoIncrement(conn, target)
				println("已还原业务 $target（${snap.rows.size} 行）")
			}
		} finally {
			conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=1") }
		}
	}

	private fun coerce(value: Any): Any {
		return when (value) {
			is String -> value
			is Number, is Boolean -> value
			else -> value.toString()
		}
	}

	private fun bumpAutoIncrement(conn: Connection, table: String) {
		val cols = columnsOf(conn, table)
		if (cols.none { it.equals("id", ignoreCase = true) }) return
		val next = try {
			conn.createStatement().use { st ->
				st.executeQuery("SELECT IFNULL(MAX(id), 0) + 1 FROM `$table`").use { rs ->
					if (rs.next()) rs.getLong(1) else 1L
				}
			}
		} catch (_: Exception) {
			return
		}
		try {
			conn.createStatement().use { st ->
				st.execute("ALTER TABLE `$table` AUTO_INCREMENT = $next")
			}
		} catch (_: Exception) {
		}
	}

	private fun readTable(conn: Connection, table: String): ConfigSnapshot.TableSnap {
		conn.createStatement().use { st ->
			st.executeQuery("SELECT * FROM `$table`").use { rs ->
				val meta = rs.metaData
				val columns = (1..meta.columnCount).map { meta.getColumnLabel(it) }
				val rows = ArrayList<List<Any?>>()
				while (rs.next()) {
					rows += (1..meta.columnCount).map { idx -> normalize(rs.getObject(idx)) }
				}
				return ConfigSnapshot.TableSnap(columns = columns, rows = rows)
			}
		}
	}

	private fun normalize(value: Any?): Any? {
		return when (value) {
			null -> null
			is Timestamp -> value.toLocalDateTime().format(dateTimeFmt)
			is LocalDateTime -> value.format(dateTimeFmt)
			is Date -> value.toLocalDate().format(dateFmt)
			is LocalDate -> value.format(dateFmt)
			is ByteArray -> Base64.getEncoder().encodeToString(value)
			is java.math.BigDecimal -> value.toPlainString()
			else -> value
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

	private fun columnsOf(conn: Connection, table: String): Set<String> {
		val cols = LinkedHashSet<String>()
		conn.prepareStatement(
			"""
			SELECT COLUMN_NAME FROM information_schema.COLUMNS
			WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?
			""".trimIndent(),
		).use { ps ->
			ps.setString(1, table)
			ps.executeQuery().use { rs ->
				while (rs.next()) cols += rs.getString(1)
			}
		}
		return cols
	}
}
