package com.ljq.nursing.seed

/**
 * 增量给正式文书应用条件显隐（方案A：preText/postText 随 control.hide 隐藏）。
 * 仅覆盖 SKIN_TEST / TRANSFUSION_REACTION / ASSESS_PAIN 配置，不清空其它文书。
 *
 * 运行：gradlew seedVisibilityUpgrade
 */
fun main() {
	SeedDb.open(SeedVisibilityUpgrade::class.java).use { conn ->
		conn.autoCommit = false
		println("== 增量应用正式文书条件显隐 ==")
		var n = 0
		n += upsertSkinTestSheet(conn)
		n += upsertTransfusionFlowSheets(conn)
		n += upsertPainAssessSheet(conn)
		conn.commit()
		println("完成：覆盖文书 $n（皮试/输血流程/疼痛评估 条件显隐）")
	}
}

private object SeedVisibilityUpgrade
