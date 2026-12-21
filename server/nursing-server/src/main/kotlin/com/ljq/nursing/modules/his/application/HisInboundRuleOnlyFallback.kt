package com.ljq.nursing.modules.his.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.his.api.integration.CustomEventData
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.IntegrationPayload
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.allergy.infra.AllergyJdbcRepository
import org.springframework.stereotype.Component

/**
 * 无业务 Binding 入站事件的规则旁路：只监听不落库。
 * 病人上下文只来自标准 message.subject/data，规则事件码使用 message.action。
 */
@Component
class HisInboundRuleOnlyFallback(
	private val visits: AllergyJdbcRepository,
	private val mapper: ObjectMapper,
) {
	@Suppress("UNCHECKED_CAST")
	fun triggerFor(message: IntegrationMessage<IntegrationPayload>): HisRuleTrigger? {
		val fields = runCatching {
			mapper.convertValue(message.data, Map::class.java) as Map<String, Any?>
		}.getOrDefault(emptyMap()).toMutableMap()
		if (message.data is CustomEventData) {
			fields.putAll((message.data as CustomEventData).facts)
		}

		val subject = message.subject
		val dataVisitNo = scalarText(fields["visitNo"])
		val visitNo = dataVisitNo ?: subject?.visitNo?.trim()?.takeIf { it.isNotEmpty() }
		if (dataVisitNo != null && subject?.visitNo != null && dataVisitNo != subject.visitNo) {
			throw BizException.badRequest("事件 data.visitNo 与 subject.visitNo 不符: ${message.action}")
		}
		val dataPatientId = scalarText(fields["patientId"])
		val patientId = dataPatientId ?: subject?.patientId?.trim()?.takeIf { it.isNotEmpty() }
		if (dataPatientId != null && subject?.patientId != null && dataPatientId != subject.patientId) {
			throw BizException.badRequest("事件 data.patientId 与 subject.patientId 不符: ${message.action}")
		}

		if (message.category == IntegrationCategories.CUSTOM && visitNo == null) {
			throw BizException.badRequest("CUSTOM 事件必须带 visitNo: ${message.action}")
		}
		if (visitNo == null) return null
		val visit = visits.findVisitByCureNo(visitNo)
		if (message.category == IntegrationCategories.CUSTOM && visit == null) {
			throw BizException.badRequest("CUSTOM 事件就诊不存在: $visitNo")
		}
		if (visit == null) return null
		if (patientId != null && patientId != visit.patientId) {
			throw BizException.badRequest("事件 patientId 与就诊不符: ${message.action} visitNo=$visitNo")
		}
		return HisRuleTrigger(
			eventCode = message.action,
			patientId = visit.patientId,
			visitId = visit.visitId.toString(),
			cureNo = visitNo,
			payload = fields,
		)
	}

	/** 标量安全转字符串：厂家数字标量不视为缺失。 */
	private fun scalarText(v: Any?): String? = when (v) {
		is String -> v.trim().ifBlank { null }
		is Number -> v.toString()
		else -> null
	}
}
