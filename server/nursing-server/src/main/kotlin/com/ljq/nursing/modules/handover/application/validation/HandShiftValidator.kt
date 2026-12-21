package com.ljq.nursing.modules.handover.application.validation

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.handover.api.dto.HandModelFieldVo
import com.ljq.nursing.modules.handover.api.dto.SaveHandPatientItem
import com.ljq.nursing.modules.handover.application.HandPatientModelResolver
import com.ljq.nursing.modules.handover.infra.HandJdbcRepository
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** 交班模板与病人填写内容的纯校验，不访问数据库或 Spring 上下文。 */
object HandShiftValidator {
	const val SUMMARY_MAX_LENGTH = 2000

	private val CLOCK_FORMATTER = DateTimeFormatter.ofPattern("H:mm")
	private val json = jacksonObjectMapper()

	private val MODEL_FIELD_LABELS = linkedMapOf(
		"focus_note" to "交班要点",
		"situation" to "现状(S)",
		"background" to "背景(B)",
		"assessment" to "评估(A)",
		"recommendation" to "建议(R)",
		"todo_text" to "待办",
	)

	/** 模型未配置字段时的兜底展示。 */
	val DEFAULT_MODEL_FIELDS = listOf(
		HandModelFieldVo("focus_note", "交班要点", required = false),
		HandModelFieldVo("todo_text", "待办", required = false),
	)

	fun parseDate(text: String): LocalDate {
		return try {
			LocalDate.parse(text.trim())
		} catch (_: DateTimeParseException) {
			throw BizException.badRequest("日期格式应为 yyyy-MM-dd")
		}
	}

	fun normalizeTemplateCode(raw: String?): String {
		val text = raw?.trim()?.uppercase().orEmpty()
		if (text.isEmpty() || text.length > 32) {
			throw BizException.badRequest("班次编码不能为空且不超过 32 字符")
		}
		if (!text.matches(Regex("^[A-Z0-9_\\-]+$"))) {
			throw BizException.badRequest("班次编码仅支持字母数字下划线短横线")
		}
		return text
	}

	fun normalizeClock(raw: String?): String {
		val text = raw?.trim().orEmpty()
		parseClock(text) ?: throw BizException.badRequest("时间格式应为 HH:mm")
		return text
	}

	fun parseClock(text: String): LocalTime? {
		return try {
			LocalTime.parse(text.trim(), CLOCK_FORMATTER)
		} catch (_: Exception) {
			try {
				LocalTime.parse(text.trim())
			} catch (_: Exception) {
				null
			}
		}
	}

	/** 展示/校验字段：包含已停用模型，避免历史交班单字段丢失。 */
	fun parseModelFields(raw: String?): List<HandModelFieldVo> {
		val array = try {
			json.readTree(raw ?: "[]")
		} catch (_: Exception) {
			return emptyList()
		}
		if (array == null || !array.isArray) return emptyList()
		return array.mapNotNull { node ->
			val code = node.path("code").asText("").trim()
			val label = MODEL_FIELD_LABELS[code] ?: return@mapNotNull null
			HandModelFieldVo(
				code = code,
				label = label,
				required = node.path("required").asBoolean(false),
			)
		}.distinctBy { it.code }
	}

	fun validateSummary(summary: String?): String {
		val value = summary ?: throw BizException.badRequest("缺少综述内容")
		if (value.length > SUMMARY_MAX_LENGTH) {
			throw BizException.badRequest("综述最多 $SUMMARY_MAX_LENGTH 字")
		}
		return value
	}

	fun validateRequiredFields(
		row: HandJdbcRepository.PatientRow,
		item: SaveHandPatientItem?,
		fields: List<HandModelFieldVo>,
	) {
		val values = mapOf(
			"focus_note" to (item?.focusNote ?: row.focusNote),
			"situation" to (item?.situation ?: row.situation),
			"background" to (item?.background ?: row.background),
			"assessment" to (item?.assessment ?: row.assessment),
			"recommendation" to (item?.recommendation ?: row.recommendation),
			"todo_text" to (item?.todoText ?: row.todoText),
		)
		for (field in fields) {
			if (!field.required) continue
			if (values[field.code].isNullOrBlank()) {
				throw BizException.badRequest(
					"床${row.bedNo.orEmpty()} ${row.patientName.orEmpty()} 的「${field.label}」为必填",
				)
			}
		}
	}

	/** 人工填写的文案按库列长度校验，避免超长直接打到 SQL 层。 */
	fun validateNoteLengths(
		row: HandJdbcRepository.PatientRow,
		item: SaveHandPatientItem,
	) {
		val values = linkedMapOf(
			"focus_note" to item.focusNote,
			"situation" to item.situation,
			"background" to item.background,
			"assessment" to item.assessment,
			"recommendation" to item.recommendation,
			"todo_text" to item.todoText,
		)
		for ((code, value) in values) {
			if (value == null) continue
			val max = HandPatientModelResolver.FIELD_MAX_LENGTH.getValue(code)
			if (value.length > max) {
				val label = MODEL_FIELD_LABELS[code] ?: code
				throw BizException.badRequest(
					"床${row.bedNo.orEmpty()} ${row.patientName.orEmpty()} 的「$label」最多 $max 字",
				)
			}
		}
	}
}
