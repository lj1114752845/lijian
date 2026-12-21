package com.ljq.nursing.seed

import java.sql.Connection

internal object SeedSheetOps {
	fun clearSheetTablesAndCategory(conn: Connection) {
		listOf(
			"DELETE FROM lmn_sheet_record_detail",
			"DELETE FROM lmn_sheet_record",
			"DELETE FROM lmn_sheet_item_option",
			"DELETE FROM lmn_sheet_item",
			"DELETE FROM lmn_sheet",
			"DELETE FROM lmn_sys_metadata WHERE category = 'SHEET_CATEGORY'",
		).forEach { sql ->
			val n = conn.createStatement().use { it.executeUpdate(sql) }
			println("$sql → $n")
		}
	}
}
