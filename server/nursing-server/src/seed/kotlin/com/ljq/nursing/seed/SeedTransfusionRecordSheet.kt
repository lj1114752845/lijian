package com.ljq.nursing.seed

/**
 * 仅写入/覆盖输血相关文书（记录单 + 前评估/中体征/后评估/反应处置）与分类 RECORD，不清空其它文书。
 *
 * 运行：gradlew seedTransfusionSheets
 */
fun main() {
	SeedDb.open(SeedTransfusionRecordSheet::class.java).use { conn ->
		conn.autoCommit = false
		println("== 增量写入输血记录单与流程文书 ==")
		val record = upsertTransfusionRecordSheet(conn)
		val flowSheets = upsertTransfusionFlowSheets(conn)
		conn.commit()
		println("完成：文书 ${record + flowSheets}（记录单 + 前评估/中体征/后评估/反应处置）")
	}
}

private object SeedTransfusionRecordSheet
