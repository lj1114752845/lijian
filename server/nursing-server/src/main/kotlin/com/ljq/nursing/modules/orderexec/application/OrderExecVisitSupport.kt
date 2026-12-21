package com.ljq.nursing.modules.orderexec.application

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.modules.patient.infra.core.CoreVisitJdbcRepository
import org.springframework.stereotype.Component

@Component
class OrderExecVisitSupport(
	private val visits: CoreVisitJdbcRepository,
	private val objectMapper: ObjectMapper,
) {
	fun visitLocate(cureNo: String): HisVisitLocate? = visits.findVisitLocateByCureNo(cureNo)?.let { row ->
		HisVisitLocate(
			patientId = row.patientId,
			visitId = row.visitId,
			wardCode = row.wardCode,
			wardName = row.wardName,
			deptCode = row.deptCode,
			deptName = row.deptName,
			bedNo = row.bedNo,
			visitSqNo = row.visitSqNo,
			visitTypeCode = row.visitTypeCode,
			visitTypeName = row.visitTypeName,
		)
	}

	fun parsePayload(raw: String?): Map<String, Any?> {
		val text = raw?.trim().orEmpty()
		if (text.isEmpty()) return emptyMap()
		return try {
			objectMapper.readValue(text, object : TypeReference<Map<String, Any?>>() {})
		} catch (_: Exception) {
			emptyMap()
		}
	}
}
