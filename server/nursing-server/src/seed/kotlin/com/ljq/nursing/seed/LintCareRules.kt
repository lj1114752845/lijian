package com.ljq.nursing.seed

import com.ljq.nursing.modules.care.application.CareSourceTypes
import com.ljq.nursing.modules.care.application.trigger.TriggerContextBuilder

/**
 * 规则脚本路径体检：扫 `lmn_care_rule.branches_json`。
 *
 * 1) 残留旧上下文路径：2026-11-20 起脚本源数据统一在 `Data`（+ `Patient` / `Visit` / `Item` /
 *    `now` 等环境键/投影）。旧键（`payload.*` / `obj.*` / `Task.*` / `Sheet.*` / `His.*` /
 *    `Qc.*` / 顶层 `taskId` 等）在运行期表现为「字段缺失 → false」，**不报错、只静默不生效**。
 * 2) `Data.<键>` 拼写：`SHEET` / `TASK` 的键是闭合集合，写错同样是静默 false。
 *    HIS 入站/出站的键由厂家报文字段决定（开放集合），不在此校验。
 *
 * 运行：`gradlew lintCareRules`
 */
fun main() {
	SeedDb.open(LintCareRules::class.java).use { conn ->
		val prefixHits = listOf("ItemMap", "payload.", "obj.", "Task.", "Sheet.", "His.", "Qc.")
		val bareKeyRegex = Regex(
			"""(?<![.\w])(taskId|taskType|taskTitle|taskSourceType|taskSourceRefId|sheetCode|recordId)\b""",
		)
		val dataKeyRegex = Regex("""\bData\.([A-Za-z_][A-Za-z0-9_]*)""")
		var closedKeyRules = 0
		val legacy = ArrayList<Pair<String, List<String>>>()
		val typos = ArrayList<Triple<String, String, List<String>>>()
		conn.prepareStatement("SELECT code, source_type, branches_json FROM lmn_care_rule ORDER BY code").use { ps ->
			ps.executeQuery().use { rs ->
				while (rs.next()) {
					val code = rs.getString(1) ?: continue
					val sourceType = rs.getString(2)?.trim()?.uppercase().orEmpty()
					val json = rs.getString(3).orEmpty()
					val hits = LinkedHashSet<String>()
					prefixHits.filterTo(hits) { json.contains(it) }
					bareKeyRegex.findAll(json).mapTo(hits) { it.value }
					if (hits.isNotEmpty()) legacy += code to hits.toList()

					val known = knownDataKeys(sourceType) ?: continue
					closedKeyRules++
					val unknown = dataKeyRegex.findAll(json)
						.map { it.groupValues[1] }
						.filterNot { it in known }
						.distinct()
						.toList()
					if (unknown.isNotEmpty()) typos += Triple(code, sourceType, unknown)
				}
			}
		}
		if (legacy.isEmpty() && typos.isEmpty()) {
			println(
				"lintCareRules：全部规则通过（其中 $closedKeyRules 条 SHEET/TASK 规则按键白名单校验；" +
					"HIS / HIS_OUT 的键来自厂家报文，属开放集合不校验）。",
			)
			return@use
		}
		if (legacy.isNotEmpty()) {
			println("lintCareRules：${legacy.size} 条规则仍引用旧路径（运行期会静默不命中）：")
			for ((code, hits) in legacy) {
				println("  - $code: ${hits.joinToString(", ")}")
			}
			println("迁移参考：payload.x/obj.x -> Data.x；Task.x -> Data.x；Sheet.x -> Data.x；His.statusCode -> Data.outcome.statusCode")
		}
		if (typos.isNotEmpty()) {
			println("lintCareRules：${typos.size} 条规则的 Data 键不在该触发源的闭合集合内（运行期恒为 false）：")
			for ((code, sourceType, keys) in typos) {
				println("  - $code($sourceType): ${keys.joinToString(", ")}")
			}
			println("可用键见 TriggerContextBuilder.SHEET_DATA_KEYS / TASK_DATA_KEYS")
		}
		error("lintCareRules 未通过：请先修好上述规则再启用")
	}
}

/** 闭合键集合适用的触发源；HIS / HIS_OUT 的键来自厂家报文，无法静态校验。 */
private fun knownDataKeys(sourceType: String): Set<String>? = when (sourceType) {
	CareSourceTypes.SHEET -> TriggerContextBuilder.SHEET_DATA_KEYS
	CareSourceTypes.TASK -> TriggerContextBuilder.TASK_DATA_KEYS
	else -> null
}

private object LintCareRules
