package com.ljq.nursing.seed

/**
 * 仅写入/覆盖质控检查整改专用文书（QC_CK_*），scope=CHECK。
 *
 * 运行：gradlew seedQcCheckSheets
 */
fun main() {
	SeedDb.open(SeedQcCheckSheets::class.java).use { conn ->
		conn.autoCommit = false
		println("== 增量写入检查整改文书 QC_CK_* ==")
		val n = upsertQcCheckSheets(conn)
		conn.commit()
		println("完成：文书 $n（措施文书行 → scope=CHECK）")
	}
}

private object SeedQcCheckSheets
