package com.ljq.nursing.modules.bedside.application

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.modules.bedside.api.dto.BedsideWorkVo
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import org.springframework.stereotype.Component

/** 床旁作业行 → 通用只读 VO；每行只解析一次当前动作，其余 UI 字段纯解析。 */
@Component
class BedsideWorkVoMapper(
	private val stepUi: BedsideStepUi,
	private val flow: BedsideFlowConfigService,
	private val mapper: ObjectMapper,
) {
	fun toVo(row: BedsideWorkRow): BedsideWorkVo {
		val step = stepUi.currentActionRow(row)
		return BedsideWorkVo(
			id = row.id,
			category = row.category,
			flowVersion = row.flowVersion,
			status = row.status,
			currentAction = row.currentAction?.trim()?.takeIf { it.isNotEmpty() } ?: step?.action,
			cureNo = row.cureNo,
			patientId = row.patientId,
			visitId = row.visitId,
			wardCode = row.wardCode,
			title = row.title,
			barcode = row.barcode,
			sourceType = row.sourceType,
			sourceRefId = row.sourceRefId,
			payload = parsePayload(row.payload),
			beforeComplete = flow.scanSteps(step),
			nextActionName = step?.actionName,
			nextSheetCode = flow.sheetCode(step),
			requireSecondCheck = flow.secondCheck(step),
			planTime = row.planTime,
			dueTime = row.dueTime,
			startedAt = row.startedAt,
			endedAt = row.endedAt,
		)
	}

	private fun parsePayload(raw: String?): Map<String, Any?>? {
		if (raw.isNullOrBlank()) return null
		return try {
			mapper.readValue(raw, object : TypeReference<Map<String, Any?>>() {})
		} catch (_: Exception) {
			null
		}
	}
}
