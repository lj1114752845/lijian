package com.ljq.nursing.seed

/**
 * 重置全院默认的交班模型匹配规则。
 *
 * 现阶段规则只用「护理级别 + 风险标」判断（病危/病重值域不统一，暂不作为规则依据）：
 *   - 特级护理，或风险标含 危/重 → SBAR 重点交班
 *   - 其余 → NORMAL 普通交班
 *
 * 只动全院（ward_code=''）的基线模型行，保留病区自定义规则。
 * `gradlew seedHandModelRules`
 */
private object SeedHandModelRules

private const val EXPR_SBAR =
	"""nurseLevel = "SPECIAL" or ${'$'}contains(riskTags, "危") or ${'$'}contains(riskTags, "重")"""

fun main() {
	SeedDb.open(SeedHandModelRules::class.java).use { conn ->
		conn.autoCommit = false
		conn.createStatement().use { st ->
			val deleted = st.executeUpdate(
				"""
				DELETE FROM lmn_hand_patient_model_rule
				WHERE ward_code = '' AND model_code IN ('NORMAL', 'SBAR', 'DISCHARGE')
				""".trimIndent(),
			)
			println("deleted baseline rules=$deleted")
		}
		conn.prepareStatement(
			"""
			INSERT INTO lmn_hand_patient_model_rule (
				model_code, priority, match_json, ward_code, enabled,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, '', 1, CURRENT_TIMESTAMP, 'SYSTEM', '系统初始化')
			""".trimIndent(),
		).use { ps ->
			insert(ps, "NORMAL", 10, "true")
			insert(ps, "SBAR", 100, EXPR_SBAR)
		}
		conn.commit()
		println("seedHandModelRules done")
	}
}

private fun insert(ps: java.sql.PreparedStatement, modelCode: String, priority: Int, matchJson: String) {
	ps.setString(1, modelCode)
	ps.setInt(2, priority)
	ps.setString(3, matchJson)
	ps.executeUpdate()
	println("rule $modelCode priority=$priority match=$matchJson")
}
