package com.ljq.nursing.seed

/**
 * 清空本地文书五表，以及 lmn_sys_metadata 中 SHEET_CATEGORY。
 * 不动 sys/pat/hand 其他数据。
 *
 * 运行：gradlew clearSheetData
 */
fun main() {
	SeedDb.open(ClearSheetData::class.java).use { conn ->
		conn.autoCommit = false
		SeedSheetOps.clearSheetTablesAndCategory(conn)
		conn.commit()
		println("文书数据与 SHEET_CATEGORY 已清空")
	}
}

private object ClearSheetData
