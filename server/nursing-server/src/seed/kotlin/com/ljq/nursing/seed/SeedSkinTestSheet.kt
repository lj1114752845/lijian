package com.ljq.nursing.seed

/**
 * 仅写入/覆盖「皮试单」(SKIN_TEST) 与分类 RECORD，不清空其它文书。
 *
 * 运行：gradlew seedSkinTestSheet
 */
fun main() {
	SeedDb.open(SeedSkinTestSheet::class.java).use { conn ->
		conn.autoCommit = false
		println("== 增量写入皮试单 SKIN_TEST ==")
		val n = upsertSkinTestSheet(conn)
		conn.commit()
		println("完成：文书 $n（评估树 → 护理记录 → 皮试单）")
	}
}

private object SeedSkinTestSheet
