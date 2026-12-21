package com.ljq.nursing.seed

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper

/**
 * 把交班模型匹配规则的旧 JSON 对象写法迁移为 JSONata 布尔表达式。
 *
 * 旧写法（restore 基线遗留）运行时只会求值出对象，`matches()` 判定为非命中，
 * 导致所有规则失效、只剩代码兜底。已是 JSONata 表达式或 true 的行不动。
 *
 * `gradlew fixHandModelRules`
 */
private object FixHandModelRules

fun main() {
	val mapper = jacksonObjectMapper()
	SeedDb.open(FixHandModelRules::class.java).use { conn ->
		val rows = ArrayList<Triple<Long, String, String>>()
		conn.prepareStatement(
			"SELECT id, model_code, match_json FROM lmn_hand_patient_model_rule ORDER BY id",
		).use { ps ->
			ps.executeQuery().use { rs ->
				while (rs.next()) {
					rows += Triple(
						rs.getLong("id"),
						rs.getString("model_code") ?: "",
						rs.getString("match_json") ?: "",
					)
				}
			}
		}
		var fixed = 0
		conn.prepareStatement(
			"""
			UPDATE lmn_hand_patient_model_rule
			SET match_json = ?, update_time = CURRENT_TIMESTAMP,
				update_by = 'SYSTEM', update_name = '规则格式迁移'
			WHERE id = ?
			""".trimIndent(),
		).use { ps ->
			for ((id, modelCode, raw) in rows) {
				val next = convertLegacy(raw, mapper) ?: continue
				if (next == raw.trim()) continue
				println("id=$id model=$modelCode: $raw -> $next")
				ps.setString(1, next)
				ps.setLong(2, id)
				ps.addBatch()
				fixed++
			}
			ps.executeBatch()
		}
		println("fixHandModelRules done, updated=$fixed")
	}
}

private val KNOWN_KEYS = setOf("nurseLevels", "categories", "hasDanger")

/** 返回 null 表示不是可识别的旧格式，保持原样。 */
private fun convertLegacy(raw: String, mapper: ObjectMapper): String? {
	val text = raw.trim()
	if (text.isEmpty() || text.equals("true", ignoreCase = true)) return null
	if (!text.startsWith("{")) return null
	val node = runCatching { mapper.readTree(text) }.getOrNull() ?: return null
	if (!node.isObject) return null

	val keys = node.fieldNames().asSequence().toList()
	if (keys.isEmpty()) return "true"
	if (keys.any { it !in KNOWN_KEYS }) {
		println("skip unknown legacy keys=$keys raw=$raw")
		return null
	}

	val parts = ArrayList<String>()
	node.get("nurseLevels")?.let { arr ->
		val exprs = arrayValues(arr, mapper) { "nurseLevel = $it" }
		if (exprs.isNotEmpty()) parts += anyOf(exprs)
	}
	node.get("categories")?.let { arr ->
		val exprs = arrayValues(arr, mapper) { "category = $it" }
		if (exprs.isNotEmpty()) parts += anyOf(exprs)
	}
	node.get("hasDanger")?.let { v ->
		if (v.isBoolean) parts += "hasDanger = ${v.booleanValue()}"
	}
	if (parts.isEmpty()) return null
	return parts.joinToString(" and ")
}

private fun arrayValues(node: JsonNode, mapper: ObjectMapper, toExpr: (String) -> String): List<String> {
	if (!node.isArray) return emptyList()
	return node.mapNotNull { el ->
		val value = el.asText("").trim().ifEmpty { null } ?: return@mapNotNull null
		toExpr(mapper.writeValueAsString(value))
	}
}

private fun anyOf(exprs: List<String>): String =
	if (exprs.size == 1) exprs[0] else "(${exprs.joinToString(" or ")})"
