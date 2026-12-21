package com.ljq.nursing.seed

import java.sql.Connection

/**
 * 文书可见性列迁移（幂等）：lmn_sheet 补 record_visible / assess_hidden。
 * - 旧 category=RECORD → record_visible=1
 * - 旧 ext_properties.HideInHistory=1 → assess_hidden=1，并从 JSON 移除该键
 * - 旧分类隐藏（category=HIDDEN/QC 或 SHEET_CATEGORY.reserved1=0）→ assess_hidden=1
 * - 回填后清空 SHEET_CATEGORY.reserved1（对分类已废弃），并修正旧备注口径
 * 只加列与回填标志，不动文书内容。
 *
 * `gradlew migrateSheetVisibility`
 */
private object MigrateSheetVisibility

fun main() {
	SeedDb.open(MigrateSheetVisibility::class.java).use { conn ->
		conn.autoCommit = false
		ensureColumn(
			conn,
			"lmn_sheet",
			"record_visible",
			"TINYINT NOT NULL DEFAULT 0 COMMENT '1=护理记录页可见并可查询；0=记录页不出现'",
			"tags",
		)
		ensureColumn(
			conn,
			"lmn_sheet",
			"assess_hidden",
			"TINYINT NOT NULL DEFAULT 0 COMMENT '1=评估目录与评估历史不可见；0=可见'",
			"record_visible",
		)

		exec(
			conn,
			"UPDATE lmn_sheet SET record_visible = 1 WHERE UPPER(category) = 'RECORD' AND record_visible = 0",
		)
		exec(
			conn,
			"UPDATE lmn_sheet SET assess_hidden = 1 " +
				"WHERE assess_hidden = 0 AND ext_properties IS NOT NULL AND JSON_VALID(ext_properties) " +
				"AND COALESCE(JSON_UNQUOTE(JSON_EXTRACT(ext_properties, '$.HideInHistory')), '0') IN ('1', 'true')",
		)
		exec(
			conn,
			"UPDATE lmn_sheet SET assess_hidden = 1 " +
				"WHERE assess_hidden = 0 AND UPPER(category) IN ('HIDDEN', 'QC')",
		)
		exec(
			conn,
			"UPDATE lmn_sheet s JOIN lmn_sys_metadata m " +
				"ON m.category = 'SHEET_CATEGORY' AND m.code = s.category " +
				"SET s.assess_hidden = 1 WHERE s.assess_hidden = 0 AND m.reserved1 = '0'",
		)
		exec(
			conn,
			"UPDATE lmn_sheet SET ext_properties = JSON_REMOVE(ext_properties, '$.HideInHistory') " +
				"WHERE ext_properties IS NOT NULL AND JSON_VALID(ext_properties) " +
				"AND JSON_CONTAINS_PATH(ext_properties, 'one', '$.HideInHistory')",
		)
		// 分类 reserved1 已无业务含义：回填完成后清空，并修正旧备注口径
		val clearedReserved1 = exec(
			conn,
			"UPDATE lmn_sys_metadata SET reserved1 = NULL " +
				"WHERE category = 'SHEET_CATEGORY' AND reserved1 IS NOT NULL",
		)
		val fixedRemarks = exec(
			conn,
			"UPDATE lmn_sys_metadata " +
				"SET remark = REPLACE(remark, 'reserved1=0 不进临床新建目录', '评估隐藏，不进评估目录') " +
				"WHERE category = 'SHEET_CATEGORY' AND remark LIKE '%reserved1=0 不进临床新建目录%'",
		)
		conn.commit()
		println("  SHEET_CATEGORY.reserved1 cleared=$clearedReserved1 remark updated=$fixedRemarks")

		conn.createStatement().use { st ->
			st.executeQuery(
				"SELECT COUNT(*), SUM(record_visible = 1), SUM(assess_hidden = 1) FROM lmn_sheet",
			).use { rs ->
				rs.next()
				println(
					"migrateSheetVisibility done: sheet=${rs.getInt(1)} " +
						"record_visible=${rs.getInt(2)} assess_hidden=${rs.getInt(3)}",
				)
			}
			st.executeQuery(
				"SELECT category, COUNT(*), SUM(record_visible = 1), SUM(assess_hidden = 1) " +
					"FROM lmn_sheet GROUP BY category ORDER BY category",
			).use { rs ->
				while (rs.next()) {
					println(
						"  ${rs.getString(1)} total=${rs.getInt(2)} " +
							"record=${rs.getInt(3)} hidden=${rs.getInt(4)}",
					)
				}
			}
		}
	}
}

private fun exec(conn: Connection, sql: String): Int =
	conn.createStatement().use { it.executeUpdate(sql) }

private fun ensureColumn(conn: Connection, table: String, column: String, definition: String, after: String) {
	val exists = conn.prepareStatement(
		"SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE() " +
			"AND table_name = ? AND column_name = ? LIMIT 1",
	).use { ps ->
		ps.setString(1, table)
		ps.setString(2, column)
		ps.executeQuery().use { it.next() }
	}
	if (exists) {
		println("  = $table.$column 已存在")
		return
	}
	conn.createStatement().use {
		it.execute("ALTER TABLE $table ADD COLUMN $column $definition AFTER $after")
	}
	println("  + $table.$column")
}
