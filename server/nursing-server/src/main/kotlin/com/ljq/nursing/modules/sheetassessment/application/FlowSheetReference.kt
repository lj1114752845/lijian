package com.ljq.nursing.modules.sheetassessment.application

import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodFlowStepJdbcRepository
import org.springframework.stereotype.Component

@Component
class FlowSheetReference(
	private val bedsideSteps: BedsideFlowStepJdbcRepository,
	private val bloodSteps: BloodFlowStepJdbcRepository,
) {
	fun referenced(sheetCode: String): Boolean {
		val code = sheetCode.trim()
		if (code.isEmpty()) return false
		return bedsideSteps.isSheetReferenced(code) || bloodSteps.isSheetReferenced(code)
	}

	fun referencedCodes(): Set<String> = bedsideSteps.referencedSheetCodes() + bloodSteps.referencedSheetCodes()
}
