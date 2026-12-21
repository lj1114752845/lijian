package com.ljq.nursing.modules.care.application

import com.ljq.nursing.modules.patient.infra.core.CoreVisitJdbcRepository
import org.springframework.stereotype.Component

@Component
class CarePatientVisitSnapshot(
	private val visits: CoreVisitJdbcRepository,
) {
	data class Snap(
		val patientId: String,
		val visitId: String?,
		val wardCode: String?,
		val patient: Map<String, Any?>,
		val visit: Map<String, Any?>,
	)

	fun load(cureNo: String): Snap? = visits.findRuleContextByCureNo(cureNo)?.let { row ->
		Snap(row.patientId, row.visitId, row.wardCode, row.patient, row.visit)
	}
}
