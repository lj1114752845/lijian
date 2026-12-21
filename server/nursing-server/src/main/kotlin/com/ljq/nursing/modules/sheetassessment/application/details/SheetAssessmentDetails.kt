package com.ljq.nursing.modules.sheetassessment.application.details

import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentDetailCellVo
import com.ljq.nursing.modules.sheetassessment.application.SheetAssessmentDetailsCodec
import com.ljq.nursing.modules.sheetassessment.application.persist.PersistCommand
import com.ljq.nursing.modules.sheetassessment.infra.SheetAssessmentJdbcRepository
import org.springframework.stereotype.Component
import java.math.BigDecimal

@Component
class SheetAssessmentDetails(
	private val codec: SheetAssessmentDetailsCodec,
) {
	fun forOpen(row: SheetAssessmentJdbcRepository.RecordRow): Map<String, SheetAssessmentDetailCellVo> =
		codec.parse(row.detailsJson).orEmpty()

	fun serialize(details: Map<String, SheetAssessmentDetailCellVo>): String = codec.serialize(details)

	fun writesToCells(
		writes: List<SheetAssessmentJdbcRepository.DetailWrite>,
	): Map<String, SheetAssessmentDetailCellVo> {
		val cells = LinkedHashMap<String, SheetAssessmentDetailCellVo>()
		for (write in writes) {
			cells[write.fieldCode] = SheetAssessmentDetailCellVo(
				value = write.value,
				text = write.text,
				additionalText = write.additionalText,
				score = write.score,
				mappingCode = write.mappingCode,
			)
		}
		return cells
	}

	fun toWrites(
		details: Map<String, SheetAssessmentDetailCellVo>,
	): List<SheetAssessmentJdbcRepository.DetailWrite> = details.mapNotNull { (code, cell) ->
		val fieldCode = code.trim()
		if (fieldCode.isEmpty() || isBlank(cell)) return@mapNotNull null
		SheetAssessmentJdbcRepository.DetailWrite(
			fieldCode = fieldCode,
			mappingCode = cell.mappingCode?.trim()?.ifBlank { null },
			value = cell.value?.trim()?.ifBlank { null },
			text = cell.text?.trim()?.ifBlank { null },
			additionalText = cell.additionalText?.trim()?.ifBlank { null },
			score = cell.score ?: BigDecimal.ZERO,
		)
	}

	fun mergePatch(
		base: Map<String, SheetAssessmentDetailCellVo>,
		patch: Map<String, SheetAssessmentDetailCellVo>,
	): Map<String, SheetAssessmentDetailCellVo> {
		val merged = LinkedHashMap(base)
		for ((rawCode, cell) in patch) {
			val code = rawCode.trim()
			if (code.isEmpty()) continue
			if (isBlank(cell)) {
				merged.remove(code)
			} else {
				merged[code] = SheetAssessmentDetailCellVo(
					value = cell.value?.trim()?.ifBlank { null },
					text = cell.text?.trim()?.ifBlank { null },
					additionalText = cell.additionalText?.trim()?.ifBlank { null },
					score = cell.score ?: BigDecimal.ZERO,
					mappingCode = cell.mappingCode?.trim()?.ifBlank { null },
				)
			}
		}
		return merged
	}

	internal fun resolveForPersist(
		cmd: PersistCommand,
		existing: SheetAssessmentJdbcRepository.RecordRow?,
	): Map<String, SheetAssessmentDetailCellVo> {
		if (existing == null) return writesToCells(toWrites(cmd.details))
		if (!cmd.detailsProvided) return forOpen(existing)
		if (cmd.detailsMerge) return mergePatch(forOpen(existing), cmd.details)
		return writesToCells(toWrites(cmd.details))
	}

	private fun isBlank(cell: SheetAssessmentDetailCellVo): Boolean {
		val value = cell.value?.trim()?.ifBlank { null }
		val text = cell.text?.trim()?.ifBlank { null }
		val additional = cell.additionalText?.trim()?.ifBlank { null }
		val score = cell.score ?: BigDecimal.ZERO
		return value == null && text == null && additional == null && score.compareTo(BigDecimal.ZERO) == 0
	}
}
