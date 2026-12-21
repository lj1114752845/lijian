package com.ljq.nursing.modules.qc.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.qc.api.dto.CompleteQcRiskMeasureRequest
import com.ljq.nursing.modules.qc.api.dto.QcRiskMeasureCompleteVo
import com.ljq.nursing.modules.qc.api.dto.QcRiskMeasureTodoVo
import com.ljq.nursing.modules.qc.application.QcRiskService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 高危防护措施待办：护理完成；质控仅可查 pending，不可代完成。 */
@RestController
@PreAuthorize("isAuthenticated()")
@RequestMapping("/api/qc/risk-measures")
class QcRiskMeasureController(
	private val service: QcRiskService,
) {
	@GetMapping("/mine")
	@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_QC_RISK}')")
	fun mine(): ApiResult<List<QcRiskMeasureTodoVo>> {
		return ApiResult.ok(service.listMyOpenMeasures(SecurityUsers.require()))
	}

	@GetMapping("/pending")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_RISK_VIEW}')")
	fun pending(): ApiResult<List<QcRiskMeasureTodoVo>> {
		return ApiResult.ok(service.listPendingOpenMeasures(SecurityUsers.require()))
	}

	@PostMapping("/{measureId}/complete")
	@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_QC_RISK}')")
	fun completeMine(
		@PathVariable measureId: Long,
		@RequestBody(required = false) request: CompleteQcRiskMeasureRequest?,
	): ApiResult<QcRiskMeasureCompleteVo> {
		val vo = service.completeMyMeasure(
			SecurityUsers.require(),
			measureId,
			request ?: CompleteQcRiskMeasureRequest(),
		)
		return ApiResult.ok(
			vo,
			message = if (vo.completed) "措施已完成" else "证据已保存，请继续提交其余证据",
		)
	}
}
