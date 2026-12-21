package com.ljq.nursing.modules.vital.application

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.vital.api.dto.SaveVitalDayItemRequest
import com.ljq.nursing.modules.vital.api.dto.VitalDayItemVo
import com.ljq.nursing.modules.vital.infra.VitalDayItemJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.LocalDateTime

/**
 * 体温单日项目配置唯一真相：
 * - [code] 落库 item_code
 * - [chartKey] 体温单底栏槽
 * - [mapping] 可选保留字段（IO 主路径为 EXTRACT.IO_LINE）
 */
@Service
class VitalDayItemService(
	private val repo: VitalDayItemJdbcRepository,
	private val objectMapper: ObjectMapper,
) {
	companion object {
		const val WIDGET_NUMBER = "NUMBER"
		const val WIDGET_TEXT = "TEXT"
		const val WIDGET_SUGGEST = "SUGGEST"
		val WIDGETS: Set<String> = setOf(WIDGET_NUMBER, WIDGET_TEXT, WIDGET_SUGGEST)

		const val SOURCE_HAND = "HAND"
		const val SOURCE_IO_SHEET = "IO_SHEET"
		const val SOURCE_ALLERGY = "ALLERGY"
		val SOURCES: Set<String> = setOf(SOURCE_HAND, SOURCE_IO_SHEET, SOURCE_ALLERGY)

		const val SPAN_HALF = "HALF"
		const val SPAN_FULL = "FULL"
		val SPANS: Set<String> = setOf(SPAN_HALF, SPAN_FULL)

		/** 引擎已有底栏槽 */
		val CHART_KEYS: Set<String> = setOf(
			"intake", "output", "urine", "stool", "drainage", "height", "weight", "allergy",
		)

		private val CODE_PATTERN = Regex("^[a-z][a-z0-9_]{0,31}$")

		val DEFAULTS: List<VitalDayItemVo> = listOf(
			VitalDayItemVo("intake", "总入量", SOURCE_IO_SHEET, "ml", 10, WIDGET_NUMBER, SPAN_HALF, 1, null, "intake", "io_total_in", bd("0"), bd("20000")),
			VitalDayItemVo("output", "总出量", SOURCE_IO_SHEET, "ml", 20, WIDGET_NUMBER, SPAN_HALF, 1, null, "output", "io_total_out", bd("0"), bd("20000")),
			VitalDayItemVo("urine", "尿量", SOURCE_IO_SHEET, "ml", 30, WIDGET_NUMBER, SPAN_HALF, 1, null, "urine", "io_urine", bd("0"), bd("20000")),
			VitalDayItemVo(
				"stool", "大便", SOURCE_IO_SHEET, null, 40, WIDGET_SUGGEST, SPAN_FULL, 1,
				listOf("※", "*", "E/0", "E/1", "E/2", "0", "1", "2", "3"), "stool", "io_stool",
			),
			VitalDayItemVo("drainage", "引流量", SOURCE_IO_SHEET, "ml", 50, WIDGET_NUMBER, SPAN_HALF, 1, null, "drainage", "io_drainage", bd("0"), bd("20000")),
			VitalDayItemVo("height", "身高", SOURCE_HAND, "cm", 60, WIDGET_NUMBER, SPAN_HALF, 1, null, "height", null, bd("0"), bd("250")),
			VitalDayItemVo("weight", "体重", SOURCE_HAND, "kg", 70, WIDGET_NUMBER, SPAN_HALF, 1, null, "weight", null, bd("0"), bd("500")),
			VitalDayItemVo("allergy", "过敏药", SOURCE_ALLERGY, null, 80, WIDGET_TEXT, SPAN_FULL, 1, null, "allergy", null),
		)

		/** 底栏键：有 chartKey 用 chartKey，否则用 code（仅当 code 本身是槽名时图上才有格） */
		fun chartKeyOf(item: VitalDayItemVo): String =
			item.chartKey?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: item.code

		private fun bd(raw: String): BigDecimal = BigDecimal(raw)
	}

	fun listEnabled(): List<VitalDayItemVo> {
		val rows = repo.listEnabled()
		if (rows.isEmpty()) return DEFAULTS
		return rows.map { it.toVo() }
	}

	fun listAll(): List<VitalDayItemVo> {
		val rows = repo.listAll()
		if (rows.isEmpty()) return DEFAULTS.map { it.copy(enabled = 1) }
		return rows.map { it.toVo() }
	}

	fun enabledCodes(): Set<String> = listEnabled().map { it.code }.toSet()

	fun enabledByCode(): Map<String, VitalDayItemVo> = listEnabled().associateBy { it.code }

	@Transactional
	fun replaceAll(user: LoginUser, items: List<SaveVitalDayItemRequest>): List<VitalDayItemVo> {
		if (items.isEmpty()) {
			throw BizException.badRequest("日项目至少保留一条")
		}
		val seenCode = linkedSetOf<String>()
		val seenChart = linkedSetOf<String>()
		val seenMapping = linkedSetOf<String>()
		val normalized = items.mapIndexed { index, raw ->
			val code = raw.code.trim().lowercase()
			if (!CODE_PATTERN.matches(code)) {
				throw BizException.badRequest("写入码须为小写字母开头、字母数字下划线，最长 32：$code")
			}
			if (!seenCode.add(code)) {
				throw BizException.badRequest("日项目码重复：$code")
			}
			val widget = raw.widget.trim().uppercase()
			if (widget !in WIDGETS) {
				throw BizException.badRequest("widget 须为 ${WIDGETS.joinToString(" / ")}")
			}
			val source = raw.source.trim().uppercase()
			if (source !in SOURCES) {
				throw BizException.badRequest("source 须为 ${SOURCES.joinToString(" / ")}")
			}
			val chartRaw = raw.chartKey?.trim()?.lowercase().orEmpty()
			val chartKey = when {
				chartRaw.isEmpty() -> null
				chartRaw !in CHART_KEYS -> throw BizException.badRequest(
					"chartKey 须为空或 ${CHART_KEYS.sorted().joinToString(" / ")}",
				)
				else -> chartRaw
			}
			if (chartKey != null && !seenChart.add(chartKey)) {
				throw BizException.badRequest("底栏槽 chartKey 重复：$chartKey")
			}
			val mapRaw = raw.mapping?.trim()?.lowercase().orEmpty()
			val mapping = when {
				mapRaw.isEmpty() -> null
				else -> {
					if (!seenMapping.add(mapRaw)) {
						throw BizException.badRequest("文书映射 mapping 重复：$mapRaw")
					}
					mapRaw
				}
			}
			if (source != SOURCE_IO_SHEET && mapping != null) {
				throw BizException.badRequest("仅 IO_SHEET 可配 mapping（$code）")
			}
			val span = raw.span.trim().uppercase().ifBlank { SPAN_HALF }
			if (span !in SPANS) {
				throw BizException.badRequest("span 须为 ${SPANS.joinToString(" / ")}")
			}
			val name = raw.name.trim()
			if (name.isEmpty()) throw BizException.badRequest("名称不能为空（$code）")
			val unit = raw.unit?.trim()?.ifBlank { null }
			val enabled = if (raw.enabled == 0) 0 else 1
			val sortOrder = raw.sortOrder ?: ((index + 1) * 10)
			val options = when (widget) {
				WIDGET_SUGGEST -> normalizeSuggestOptions(raw.suggestOptions)
				else -> null
			}
			val valueMin = if (widget == WIDGET_NUMBER) raw.valueMin else null
			val valueMax = if (widget == WIDGET_NUMBER) raw.valueMax else null
			VitalBoundSupport.normalizeBoundPair(valueMin, valueMax, name)
			Normalized(code, name, widget, source, chartKey, mapping, unit, valueMin, valueMax, span, sortOrder, enabled, options)
		}
		val actor = AuditActor.of(user)
		val now = LocalDateTime.now()
		repo.deleteAll()
		for (row in normalized) {
			repo.insert(
				code = row.code,
				name = row.name,
				widget = row.widget,
				source = row.source,
				chartKey = row.chartKey,
				mapping = row.mapping,
				unit = row.unit,
				valueMin = row.valueMin,
				valueMax = row.valueMax,
				span = row.span,
				sortOrder = row.sortOrder,
				enabled = row.enabled,
				suggestOptions = row.suggestOptionsJson,
				now = now,
				operatorEmp = actor.empNo,
				operatorName = actor.name,
			)
		}
		return listAll()
	}

	private fun normalizeSuggestOptions(raw: List<String>?): String? {
		if (raw.isNullOrEmpty()) return null
		val cleaned = raw.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (cleaned.isEmpty()) return null
		return objectMapper.writeValueAsString(cleaned)
	}

	private fun VitalDayItemJdbcRepository.Row.toVo(): VitalDayItemVo {
		return VitalDayItemVo(
			code = code.trim().lowercase(),
			name = name.trim().ifBlank { code },
			source = source.trim().uppercase(),
			unit = unit?.trim()?.ifBlank { null },
			sortOrder = sortOrder,
			widget = widget.trim().uppercase(),
			span = span.trim().uppercase().ifBlank { SPAN_HALF },
			enabled = enabled,
			suggestOptions = parseSuggestOptions(suggestOptions),
			chartKey = chartKey?.trim()?.lowercase()?.ifBlank { null },
			mapping = mapping?.trim()?.lowercase()?.ifBlank { null },
			valueMin = valueMin,
			valueMax = valueMax,
		)
	}

	private fun parseSuggestOptions(raw: String?): List<String>? {
		val text = raw?.trim().orEmpty()
		if (text.isEmpty()) return null
		return try {
			objectMapper.readValue(text, object : TypeReference<List<String>>() {})
				.map { it.trim() }
				.filter { it.isNotEmpty() }
				.ifEmpty { null }
		} catch (_: Exception) {
			null
		}
	}

	private data class Normalized(
		val code: String,
		val name: String,
		val widget: String,
		val source: String,
		val chartKey: String?,
		val mapping: String?,
		val unit: String?,
		val valueMin: BigDecimal?,
		val valueMax: BigDecimal?,
		val span: String,
		val sortOrder: Int,
		val enabled: Int,
		val suggestOptionsJson: String?,
	)
}
