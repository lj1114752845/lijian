package com.ljq.nursing.seed

import java.io.File
import java.sql.Connection
import java.sql.Timestamp
import java.time.Instant

/**
 * 仅重建 `lmn_ui_layout`：先备份旧行 → 执行现行 DDL → 按 code/is_default 写回。
 * 运行：`gradlew rebuildUiLayoutTable`
 */
fun main() {
	SeedDb.open(RebuildUiLayoutTable::class.java).use { conn ->
		rebuildUiLayoutTable(conn)
	}
}

internal fun rebuildUiLayoutTable(conn: Connection) {
	val prev = conn.autoCommit
	conn.autoCommit = false
	try {
		val exists = tableExists(conn, "lmn_ui_layout")
		val backup = if (exists) dumpRows(conn) else emptyList()
		val backupFile = File("build/lmn_ui_layout-backup.jsonl")
		backupFile.parentFile.mkdirs()
		backupFile.writeText(
			backup.joinToString("\n") { row ->
				listOf(
					row.id,
					row.layoutType,
					row.code,
					row.scope,
					row.wardCode,
					row.name ?: "",
					if (row.isDefault) "1" else "0",
					row.version.toString(),
					row.layoutJson.replace("\n", "\\n"),
				).joinToString("\t")
			},
			Charsets.UTF_8,
		)
		println("备份 ${backup.size} 行 → ${backupFile.absolutePath}")

		conn.createStatement().use { stmt ->
			stmt.execute("DROP TABLE IF EXISTS lmn_ui_layout")
		}
		val sql = RebuildUiLayoutTable::class.java
			.getResource("/db/bed-layout-schema-mysql.sql")!!
			.readText(Charsets.UTF_8)
		for (statement in splitSql(sql)) {
			conn.createStatement().use { it.execute(statement) }
		}
		seedUiLayoutDefaults(conn, RebuildUiLayoutTable::class.java)
		println("已按现行 DDL 重建 lmn_ui_layout（含 QC_HOME / DASH_APP 种子）")

		val hasCode = columnExists(conn, "lmn_ui_layout", "code")
		check(hasCode) { "重建后缺少 code 列" }

		var restored = 0
		for (row in backup) {
			if (isBuiltinDefaultLayout(row.layoutType, row.code, row.scope)) {
				// 保留种子 JSON，跳过覆盖默认 QC_HOME / DASH_APP
				continue
			}
			upsertRestored(conn, row)
			restored++
		}
		conn.commit()
		println("写回旧布局 $restored 行（QC_HOME/DASH_APP DEFAULT 保留种子）")
	} catch (ex: Exception) {
		conn.rollback()
		throw ex
	} finally {
		conn.autoCommit = prev
	}
}

private data class LayoutBackup(
	val id: String,
	val layoutType: String,
	val code: String,
	val scope: String,
	val wardCode: String,
	val name: String?,
	val isDefault: Boolean,
	val layoutJson: String,
	val version: Int,
)

private fun dumpRows(conn: Connection): List<LayoutBackup> {
	val hasCode = columnExists(conn, "lmn_ui_layout", "code")
	val hasDefault = columnExists(conn, "lmn_ui_layout", "is_default")
	val sql = if (hasCode) {
		"""
		SELECT id, layout_type, code, scope, ward_code, name,
			${if (hasDefault) "is_default" else "1 AS is_default"},
			layout_json, version
		FROM lmn_ui_layout
		""".trimIndent()
	} else {
		"""
		SELECT id, layout_type, 'DEFAULT' AS code, scope, ward_code, name,
			1 AS is_default, layout_json, version
		FROM lmn_ui_layout
		""".trimIndent()
	}
	return conn.prepareStatement(sql).use { ps ->
		ps.executeQuery().use { rs ->
			val out = mutableListOf<LayoutBackup>()
			while (rs.next()) {
				out += LayoutBackup(
					id = rs.getString("id"),
					layoutType = rs.getString("layout_type"),
					code = rs.getString("code") ?: "DEFAULT",
					scope = rs.getString("scope"),
					wardCode = rs.getString("ward_code") ?: "",
					name = rs.getString("name"),
					isDefault = rs.getInt("is_default") == 1,
					layoutJson = rs.getString("layout_json"),
					version = rs.getInt("version"),
				)
			}
			out
		}
	}
}

private fun upsertRestored(conn: Connection, row: LayoutBackup) {
	conn.prepareStatement(
		"""
		INSERT INTO lmn_ui_layout (
			id, layout_type, code, scope, ward_code, name, is_default, layout_json, version,
			create_time, create_by, create_name
		) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
		ON DUPLICATE KEY UPDATE
			name = VALUES(name),
			is_default = VALUES(is_default),
			layout_json = VALUES(layout_json),
			version = VALUES(version)
		""".trimIndent(),
	).use { ps ->
		var i = 1
		ps.setString(i++, row.id)
		ps.setString(i++, row.layoutType)
		ps.setString(i++, row.code.ifBlank { "DEFAULT" })
		ps.setString(i++, row.scope)
		ps.setString(i++, row.wardCode)
		ps.setString(i++, row.name)
		ps.setInt(i++, if (row.isDefault) 1 else 0)
		ps.setString(i++, row.layoutJson)
		ps.setInt(i++, row.version.coerceAtLeast(1))
		ps.setTimestamp(i++, Timestamp.from(Instant.now()))
		ps.setString(i++, "SYSTEM")
		ps.setString(i, "布局重建写回")
		ps.executeUpdate()
	}
}

private fun tableExists(conn: Connection, table: String): Boolean =
	conn.metaData.getTables(null, null, table, null).use { it.next() } ||
		conn.metaData.getTables(null, null, table.uppercase(), null).use { it.next() }

private fun columnExists(conn: Connection, table: String, column: String): Boolean {
	conn.metaData.getColumns(null, null, table, column).use { if (it.next()) return true }
	conn.metaData.getColumns(null, null, table.uppercase(), column.uppercase()).use { if (it.next()) return true }
	return false
}

private object RebuildUiLayoutTable
