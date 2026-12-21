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
 * 全量重建前导出配置表，重建后按目标表名写回。
 * 业务表（病人、文书填写、任务实例、交班单）不在此列。
 */
internal object ConfigSnapshot {
	private val mapper: ObjectMapper = jacksonObjectMapper()
	private val dateTimeFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
	private val dateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

	/** 快照缺列时的写入默认值（目标表新增 NOT NULL 列后仍可还原旧备份）。 */
	private val columnDefaults: Map<String, Map<String, Any>> = mapOf(
		"lmn_sys_permission" to mapOf("domain" to "CLINICAL"),
		"lmn_sys_role" to mapOf("domain" to "CLINICAL"),
		"lmn_sys_user" to mapOf("account_realm" to "CLINICAL"),
	)

	/** 配置表（父表在前，便于还原时先插父再插子）。 */
	private val tables: List<String> = listOf(
		// lmn_sys_dept 不备份还原（业务快照同样排除）：组织只认 HIS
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
	)

	fun export(conn: Connection, dir: File): Int {
		dir.mkdirs()
		var n = 0
		for (target in tables) {
			if (!tableExists(conn, target)) continue
			val snap = readTable(conn, target)
			val file = File(dir, "$target.json")
			if (snap.rows.isEmpty() && file.isFile) {
				val prev = try {
					mapper.readTree(file).path("rows").size()
				} catch (_: Exception) {
					0
				}
				if (prev > 0) {
					println("保留已有备份 $target.json（$prev 行），当前表为空")
					n++
					continue
				}
			}
			file.writeText(mapper.writeValueAsString(snap), Charsets.UTF_8)
			println("已备份配置 $target.json（${snap.rows.size} 行）")
			n++
		}
		File(dir, "_manifest.txt").writeText(
			"tables=$n\n",
			Charsets.UTF_8,
		)
		return n
	}

	fun restore(conn: Connection, dir: File) {
		if (!dir.isDirectory) return
		conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=0") }
		try {
			for (target in tables.asReversed()) {
				val file = File(dir, "$target.json")
				if (!file.isFile) continue
				if (!tableExists(conn, target)) {
					println("还原跳过 $target：目标表不存在")
					continue
				}
				conn.createStatement().use { it.execute("DELETE FROM `$target`") }
			}
			for (target in tables) {
				val file = File(dir, "$target.json")
				if (!file.isFile) continue
				if (!tableExists(conn, target)) continue
				val snap = mapper.readValue(file, TableSnap::class.java)
				val targetCols = columnsOf(conn, target)
				val usable = snap.columns.filter { it in targetCols }.toMutableList()
				// 快照缺列而目标表 NOT NULL：补默认（如权限表新增 domain）
				val defaults = columnDefaults[target].orEmpty()
				for ((col, def) in defaults) {
					if (col in targetCols && col !in usable) usable += col
				}
				if (usable.isEmpty()) {
					println("还原跳过 $target：没有可写入列")
					continue
				}
				val indexes = usable.map { snap.columns.indexOf(it) }
				val placeholders = usable.joinToString(",") { "?" }
				val colSql = usable.joinToString(",") { "`$it`" }
				val sql = "INSERT INTO `$target` ($colSql) VALUES ($placeholders)"
				conn.prepareStatement(sql).use { ps ->
					for (row in snap.rows) {
						usable.forEachIndexed { i, col ->
							val src = indexes[i]
							val value = if (src >= 0) {
								row.getOrNull(src)
							} else {
								defaults[col]
							}
							if (value == null) ps.setNull(i + 1, Types.NULL) else ps.setObject(i + 1, value)
						}
						ps.addBatch()
					}
					if (snap.rows.isNotEmpty()) ps.executeBatch()
				}
				bumpAutoIncrement(conn, target)
				println("已还原配置 $target（${snap.rows.size} 行）")
			}
		} finally {
			conn.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS=1") }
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

	private fun readTable(conn: Connection, table: String): TableSnap {
		conn.createStatement().use { st ->
			st.executeQuery("SELECT * FROM `$table`").use { rs ->
				val meta = rs.metaData
				val columns = (1..meta.columnCount).map { meta.getColumnLabel(it) }
				val rows = ArrayList<List<Any?>>()
				while (rs.next()) {
					rows += (1..meta.columnCount).map { idx -> normalize(rs.getObject(idx)) }
				}
				return TableSnap(columns = columns, rows = rows)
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

	data class TableSnap(
		val columns: List<String> = emptyList(),
		val rows: List<List<Any?>> = emptyList(),
	)
}
