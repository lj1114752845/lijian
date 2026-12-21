package com.ljq.nursing.modules.handover.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.jsonata.JsonataEval
import com.ljq.nursing.modules.handover.infra.HandJdbcRepository
import com.ljq.nursing.modules.handover.infra.HandPatientModelJdbcRepository
import com.ljq.nursing.modules.metadata.domain.DangerLevelCodes
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/**
 * 按 lmn_hand_patient_model_rule 解析病人填写模型（priority 越大越优先）。
 * match_json 为 JSONata 布尔表达式；default_json 为逐字段文案对象，
 * 每个字段的值可以是固定文字，也可以是 JSONata 表达式（求值为字符串时采用结果）。
 * 求值输入为开班时就诊/病人快照（见 [buildEvalInput]），另含派生字段 category / hasDanger。
 * 空或 `true` 为兜底。
 */
@Component
class HandPatientModelResolver(
	private val jsonata: JsonataEval,
) {
	companion object {
		/** default_json 允许输出的字段，与交班病人行填写列对齐 */
		val DEFAULT_FIELD_CODES = setOf(
			"focus_note",
			"situation",
			"background",
			"assessment",
			"recommendation",
			"todo_text",
		)

		private const val MAX_DEFAULT_EXPR_LENGTH = 8000

		/** 与 lmn_hand_patient 各字段列长度对齐：默认文案与人工填写都按此校验 */
		val FIELD_MAX_LENGTH = mapOf(
			"focus_note" to 2000,
			"situation" to 1000,
			"background" to 1000,
			"assessment" to 1000,
			"recommendation" to 1000,
			"todo_text" to 1000,
		)
	}

	private val mapper = jacksonObjectMapper()
	private val log = LoggerFactory.getLogger(HandPatientModelResolver::class.java)

	/**
	 * @param category 交班行分类（当前开班多为 IN_WARD；出院场景写 DISCHARGE）
	 * @param visit 本病区在床就诊快照（字段对齐 lmn_visit + lmn_patient 联查）
	 */
	data class Context(
		val category: String,
		val visit: HandJdbcRepository.VisitSnap,
	) {
		val hasDanger: Boolean get() = DangerLevelCodes.isDanger(visit.dangerLevel)
		val nurseLevel: String? get() = visit.nurseLevel
	}

	data class Resolved(
		val modelCode: String,
		val defaults: Map<String, String>,
	)

	fun resolve(
		rules: List<HandPatientModelJdbcRepository.RuleRow>,
		models: Map<String, HandPatientModelJdbcRepository.ModelRow>,
		ctx: Context,
	): Resolved {
		val (fallbacks, concrete) = rules.partition { isFallbackMatch(it.matchJson) }
		val hit = concrete.firstOrNull { matches(it.matchJson, ctx) }
			?: fallbacks.firstOrNull()
		val code = hit?.modelCode?.takeIf { it.isNotBlank() }
			?: when {
				ctx.category == "DISCHARGE" -> "DISCHARGE"
				else -> "NORMAL"
			}
		val defaults = evaluateDefaults(models[code]?.defaultJson, ctx)
		return Resolved(modelCode = code, defaults = defaults)
	}

	/** 保存校验：须能解析，且不能求值为对象/数组。 */
	fun validateMatchExpr(matchJson: String) {
		val raw = normalizeMatchExpr(matchJson)
		val node = try {
			jsonata.evaluate(raw, sampleInput())
		} catch (ex: Exception) {
			throw IllegalArgumentException("matchJson 不是合法 JSONata: ${ex.message}", ex)
		}
		if (node.isArray || node.isObject) {
			throw IllegalArgumentException("matchJson 须求值为 boolean，不能是对象或数组")
		}
	}

	fun normalizeMatchExpr(raw: String?): String {
		val t = raw?.trim().orEmpty()
		return if (t.isEmpty()) "true" else t
	}

	fun isFallbackMatch(matchJson: String): Boolean {
		val raw = matchJson.trim()
		return raw.isEmpty() || raw.equals("true", ignoreCase = true)
	}

	fun matches(matchJson: String, ctx: Context): Boolean {
		val raw = normalizeMatchExpr(matchJson)
		return try {
			val node = jsonata.evaluate(raw, buildEvalInput(ctx))
			node.isBoolean && node.booleanValue()
		} catch (_: Exception) {
			false
		}
	}

	/**
	 * JSONata 根对象：就诊/病人快照字段（camelCase）+ category / hasDanger。
	 * 字段口径见 docs/实施与AI/database（lmn_visit / lmn_patient）。
	 */
	fun buildEvalInput(ctx: Context): Map<String, Any?> {
		val v = ctx.visit
		return linkedMapOf(
			"category" to ctx.category,
			"hasDanger" to ctx.hasDanger,
			"visitId" to v.visitId,
			"patientId" to v.patientId,
			"hisVisitId" to v.hisVisitId,
			"cureNo" to v.cureNo,
			"bedNo" to v.bedNo,
			"name" to v.name,
			"sex" to v.sex,
			"ageText" to v.ageText,
			"nurseLevel" to v.nurseLevel?.trim()?.ifBlank { null },
			"dangerLevel" to v.dangerLevel?.trim()?.ifBlank { null },
			"diagnosis" to v.diagnosis,
			// 快照是 tag_name 逗号拼接，空值给空串，避免 $contains(null, …) 报错
			"riskTags" to v.riskTags?.trim().orEmpty(),
			"status" to v.status,
		)
	}

	private fun sampleInput(): Map<String, Any?> =
		buildEvalInput(
			Context(
				category = "IN_WARD",
				visit = HandJdbcRepository.VisitSnap(
					visitId = 0L,
					patientId = "P0",
					hisVisitId = null,
					cureNo = "C0",
					bedNo = "1",
					name = "样例",
					sex = "女",
					ageText = "30岁",
					nurseLevel = "I",
					dangerLevel = null,
					diagnosis = null,
					riskTags = null,
					status = "IN",
				),
			),
		)

	/**
	 * 保存校验：default_json 须为 JSON 对象；键在字段白名单内，值为字符串（固定文案或 JSONata）。
	 */
	fun validateDefaultsExpr(raw: String?) {
		val text = raw?.trim().orEmpty()
		if (text.isEmpty()) return
		if (text.length > MAX_DEFAULT_EXPR_LENGTH) {
			throw IllegalArgumentException("默认文案过长，最多 $MAX_DEFAULT_EXPR_LENGTH 字符")
		}
		val node = try {
			mapper.readTree(text)
		} catch (ex: Exception) {
			throw IllegalArgumentException("默认文案须为 JSON 对象：${ex.message}", ex)
		}
		if (node == null || !node.isObject) {
			throw IllegalArgumentException("默认文案须为 JSON 对象，如 {\"focus_note\":\"病情稳定\"}")
		}
		node.properties().forEach { (key, value) ->
			if (key !in DEFAULT_FIELD_CODES) {
				throw IllegalArgumentException("默认文案含未知字段：$key")
			}
			if (!value.isTextual) {
				throw IllegalArgumentException("默认文案.$key 须为字符串")
			}
			val max = FIELD_MAX_LENGTH.getValue(key)
			if (value.asText().length > max) {
				throw IllegalArgumentException("默认文案.$key 超过 $max 字符")
			}
		}
	}

	private fun evaluateDefaults(raw: String?, ctx: Context): Map<String, String> {
		val text = raw?.trim().orEmpty()
		if (text.isEmpty()) return emptyMap()
		val node = try {
			mapper.readTree(text)
		} catch (ex: Exception) {
			log.warn("交班模型默认文案不是合法 JSON，字段留空：{}", ex.message)
			return emptyMap()
		}
		if (node == null || !node.isObject) {
			log.warn("交班模型默认文案未返回对象，字段留空")
			return emptyMap()
		}
		val input = buildEvalInput(ctx)
		val out = linkedMapOf<String, String>()
		node.properties().forEach { (key, value) ->
			if (key !in DEFAULT_FIELD_CODES || !value.isTextual) return@forEach
			val max = FIELD_MAX_LENGTH.getValue(key)
			val text = evaluateTemplate(value.asText(), input)
			out[key] = if (text.length > max) {
				log.warn("交班模型默认文案.$key 超过 $max 字符，已截断")
				text.take(max)
			} else {
				text
			}
		}
		return out
	}

	/**
	 * 单字段文案：先按 JSONata 求值，结果为字符串时采用；否则按固定文字原样返回。
	 * 这样固定文案与脚本可以写在同一个输入框里，无需额外标记。
	 */
	private fun evaluateTemplate(template: String, input: Map<String, Any?>): String {
		val text = template.trim()
		if (text.isEmpty()) return template
		return try {
			val node = jsonata.evaluate(text, input)
			if (node.isTextual) node.asText() else template
		} catch (_: Exception) {
			template
		}
	}
}
