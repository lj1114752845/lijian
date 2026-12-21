package com.ljq.nursing.modules.sheetassessment.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentDetailCellVo
import org.springframework.stereotype.Component

/** 评估明细 detailsJson ↔ Map 编解码（评估 / 不良事件 / 皮试等共用）。 */
@Component
class SheetAssessmentDetailsCodec(
	private val objectMapper: ObjectMapper,
) {
	fun parse(raw: String?): Map<String, SheetAssessmentDetailCellVo>? {
		val text = raw?.trim()?.ifBlank { null } ?: return null
		return try {
			val type = objectMapper.typeFactory.constructMapType(
				LinkedHashMap::class.java,
				String::class.java,
				SheetAssessmentDetailCellVo::class.java,
			)
			@Suppress("UNCHECKED_CAST")
			objectMapper.readValue(text, type) as Map<String, SheetAssessmentDetailCellVo>
		} catch (_: Exception) {
			null
		}
	}

	fun parseOrEmpty(raw: String?): Map<String, SheetAssessmentDetailCellVo> =
		parse(raw).orEmpty()

	fun serialize(details: Map<String, SheetAssessmentDetailCellVo>): String =
		objectMapper.writeValueAsString(details)
}
