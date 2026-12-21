package com.ljq.nursing.seed

/**
 * 仅写入/覆盖「一般护理记录单」(NURSE_RECORD) 与分类 RECORD，不清空其它文书。
 *
 * 运行：gradlew seedNurseRecordSheet
 */
fun main() {
	SeedDb.open(SeedNurseRecordSheet::class.java).use { conn ->
		conn.autoCommit = false
		println("== 增量写入一般护理记录单 NURSE_RECORD ==")
		val n = upsertNurseRecordSheet(conn)
		conn.commit()
		println("完成：文书 $n（高压/低压分列）")
	}
}

private object SeedNurseRecordSheet
