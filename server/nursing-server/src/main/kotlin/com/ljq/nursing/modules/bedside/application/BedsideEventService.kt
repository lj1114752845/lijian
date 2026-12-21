package com.ljq.nursing.modules.bedside.application

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.bedside.api.dto.BedsideEventVo
import com.ljq.nursing.modules.bedside.infra.BedsideEventJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.his.domain.HisOutboundPushResult
import com.ljq.nursing.modules.his.domain.HisOutboundStatus
import com.ljq.nursing.modules.his.domain.outboundPushResultOrNull
import org.springframework.stereotype.Service

/** 床旁事件台账：真实 HIS 步骤先 ACK，再与业务推进同事务落库。 */
@Service
class BedsideEventService(
	private val events: BedsideEventJdbcRepository,
	private val mapper: ObjectMapper,
) {
	fun recordAndPush(
		work: BedsideWorkRow,
		step: BedsideFlowStepRow,
		actor: AuditActor,
		otherEmpNo: String? = null,
		otherName: String? = null,
		payload: Map<String, Any?> = emptyMap(),
		push: (() -> Any?)? = null,
	): BedsideEventJdbcRepository.EventRow {
		val action = step.action.trim().uppercase()
		val key = subjectKey(work.id, action)
		events.findBySubjectKey(key)?.let { return it }
		val pushed = push?.invoke()
		val result = pushed.outboundPushResultOrNull()
		if (result != null) HisOutboundStatus.requireAck(result, "床旁执行回写失败")
		val requestId = if (result != null) {
			requireNotNull(result.requestId) { "HIS 已确认但出站结果缺少 requestId" }
		} else {
			key
		}
		val rowId = try {
			events.insert(
				BedsideEventJdbcRepository.Insert(
					workId = work.id,
					category = work.category,
					action = action,
					actionName = step.actionName,
					subjectKey = key,
					eventAt = actor.at,
					operEmpNo = actor.empNo,
					operName = actor.name,
					otherEmpNo = otherEmpNo,
					otherName = otherName,
					payloadJson = toJson(payload),
					outboundStatus = if (pushed == null) BedsideEventStatuses.LOCAL else BedsideEventStatuses.SUCCESS,
					requestId = requestId,
					hisAck = result?.status,
				),
				actor,
			)
		} catch (_: org.springframework.dao.DuplicateKeyException) {
			return events.findBySubjectKey(key) ?: error("床旁事件落库失败")
		}
		return events.findById(rowId) ?: error("床旁事件落库失败")
	}

	fun listByWork(workId: String): List<BedsideEventVo> =
		events.listByWork(workId).map { toVo(it) }

	fun findByWorkAndAction(workId: String, action: String): BedsideEventJdbcRepository.EventRow? =
		events.findByWorkAndAction(workId, action)

	private fun subjectKey(workId: String, action: String): String =
		"BE-WORK:${workId.trim()}:${action.trim().uppercase()}"

	private fun toVo(row: BedsideEventJdbcRepository.EventRow): BedsideEventVo =
		BedsideEventVo(
			id = row.id,
			category = row.category,
			action = row.action,
			actionName = row.actionName,
			eventAt = row.eventAt,
			operEmpNo = row.operEmpNo,
			operName = row.operName,
			otherEmpNo = row.otherEmpNo,
			otherName = row.otherName,
			payload = parseJson(row.payloadJson),
			outboundStatus = row.outboundStatus,
		)

	private fun toJson(value: Map<String, Any?>): String? {
		if (value.isEmpty()) return null
		return try {
			mapper.writeValueAsString(value)
		} catch (_: Exception) {
			null
		}
	}

	private fun parseJson(raw: String?): Map<String, Any?>? {
		if (raw.isNullOrBlank()) return null
		return try {
			mapper.readValue(raw, object : TypeReference<Map<String, Any?>>() {})
		} catch (_: Exception) {
			null
		}
	}
}
