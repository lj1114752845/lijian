package com.ljq.nursing.modules.sheetassessment.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentDetailCellVo
import org.springframework.stereotype.Component
import java.math.BigDecimal

@Component
class SheetAssessmentRequiredFields(
	private val sheets: SheetJdbcRepository,
	private val objectMapper: ObjectMapper,
) {
	fun assertSatisfied(
		sheetCode: String,
		cells: Map<String, SheetAssessmentDetailCellVo>,
		populatedTableItems: Set<String> = emptySet(),
	) {
		val missing = sheets.findItems(sheetCode)
			.filter { isRequired(it) && isServerCheckable(it) && !isSatisfied(it, cells, populatedTableItems) }
			.map { it.caption.ifBlank { it.code } }
		if (missing.isNotEmpty()) {
			throw BizException.badRequest("文书 $sheetCode 必填项不能为空: ${missing.joinToString("、")}")
		}
	}

	private fun isRequired(item: SheetJdbcRepository.ItemRow): Boolean {
		val raw = item.extProperties?.trim()?.ifBlank { return false } ?: return false
		return try {
			objectMapper.readTree(raw).path("Required").asInt(0) != 0
		} catch (_: Exception) {
			false
		}
	}

	private fun isServerCheckable(item: SheetJdbcRepository.ItemRow): Boolean {
		val raw = item.extProperties?.trim()?.ifBlank { return true } ?: return true
		val hidden = try {
			objectMapper.readTree(raw).path("Hide").asInt(0) != 0
		} catch (_: Exception) {
			false
		}
		// 条件显隐由 CE 按 uiExpr 求值，服务端不执行模板脚本。
		return !hidden && item.uiExpr.isNullOrBlank()
	}

	private fun isSatisfied(
		item: SheetJdbcRepository.ItemRow,
		cells: Map<String, SheetAssessmentDetailCellVo>,
		populatedTableItems: Set<String>,
	): Boolean {
		val code = item.code.trim()
		if (item.controlType.equals("TableSheet", ignoreCase = true) && code in populatedTableItems) return true
		val cell = cells[code] ?: return false
		return !cell.value.isNullOrBlank() ||
			!cell.text.isNullOrBlank() ||
			!cell.additionalText.isNullOrBlank() ||
			(cell.score ?: BigDecimal.ZERO).compareTo(BigDecimal.ZERO) != 0
	}
}
