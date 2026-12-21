package com.ljq.nursing.seed

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper

/**
 * 重置交班病人模型的可测试默认文案，并清掉已废弃的 risk_tags 字段配置。
 *
 * default_json 为逐字段文案对象：每个字段既可以写固定文字，也可以写 JSONata 表达式。
 * 表达式可用病人上下文：
 * bedNo / name / sex / ageText / diagnosis / nurseLevel / dangerLevel / hasDanger / riskTags / category。
 *
 * `gradlew seedHandPatientModels`
 */
private object SeedHandPatientModels

private val mapper = jacksonObjectMapper()

private val DEFAULTS: Map<String, Map<String, String>> = linkedMapOf(
	"NORMAL" to linkedMapOf(
		"focus_note" to "bedNo & \"床 \" & name & \"，\" & (diagnosis ? diagnosis : \"无特殊\") & \"；病情稳定，按级护理。\"",
		"todo_text" to "本班按级护理，观察病情变化。",
	),
	"SBAR" to linkedMapOf(
		"situation" to "bedNo & \"床 \" & name & \"，\" & (diagnosis ? diagnosis : \"无特殊\") & (riskTags ? \"；风险：\" & riskTags : \"\") & \"。\"",
		"background" to "diagnosis ? diagnosis : \"既往史待补充\"",
		"assessment" to "\"护理级别：\" & (nurseLevel ? nurseLevel : \"未评估\") & \"，接班复测生命体征。\"",
		"recommendation" to "床旁交接管路、皮肤及风险防范措施。",
		"todo_text" to "本班重点观察病情变化并记录。",
	),
	"DISCHARGE" to linkedMapOf(
		"focus_note" to "bedNo & \"床 \" & name & \"，本班出院，已完成出院宣教。\"",
	),
)

fun main() {
	SeedDb.open(SeedHandPatientModels::class.java).use { conn ->
		conn.autoCommit = false
		conn.prepareStatement(
			"UPDATE lmn_hand_patient_model SET default_json = ? WHERE code = ?",
		).use { ps ->
			for ((code, fields) in DEFAULTS) {
				ps.setString(1, mapper.writeValueAsString(fields))
				ps.setString(2, code)
				println("default $code updated=${ps.executeUpdate()}")
			}
		}

		val rows = conn.prepareStatement(
			"SELECT id, code, fields_json FROM lmn_hand_patient_model",
		).use { ps ->
			ps.executeQuery().use { rs ->
				buildList {
					while (rs.next()) {
						add(Triple(rs.getLong(1), rs.getString(2), rs.getString(3)))
					}
				}
			}
		}
		conn.prepareStatement(
			"UPDATE lmn_hand_patient_model SET fields_json = ? WHERE id = ?",
		).use { ps ->
			for ((id, code, fieldsJson) in rows) {
				val cleaned = removeRiskTags(fieldsJson) ?: continue
				if (cleaned == fieldsJson) continue
				ps.setString(1, cleaned)
				ps.setLong(2, id)
				ps.executeUpdate()
				println("fields $code cleaned")
			}
		}
		conn.commit()
		println("seedHandPatientModels done")
	}
}

private fun removeRiskTags(raw: String?): String? {
	val arr = runCatching { mapper.readTree(raw ?: return null) }.getOrNull() ?: return null
	if (!arr.isArray) return null
	val out = mapper.createArrayNode()
	arr.forEach { node ->
		if (node.path("code").asText("") != "risk_tags") out.add(node)
	}
	return mapper.writeValueAsString(out)
}
