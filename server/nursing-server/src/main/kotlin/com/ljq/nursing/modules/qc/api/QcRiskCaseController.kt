package com.ljq.nursing.modules.qc.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.qc.api.dto.AppendQcRiskTplMeasureRequest
import com.ljq.nursing.modules.qc.api.dto.AppendQcRiskTplMeasureResultVo
import com.ljq.nursing.modules.qc.api.dto.ClearQcRiskCaseRequest
import com.ljq.nursing.modules.qc.api.dto.QcRiskCaseVo
import com.ljq.nursing.modules.qc.api.dto.QcRiskTplItemVo
import com.ljq.nursing.modules.qc.api.dto.SaveQcRiskMeasureRequest
import com.ljq.nursing.modules.qc.application.QcRiskService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * 高危个案。
 * 只读 list/get：护理台账 [PermissionCodes.CLINICAL_QC_RISK] 或质控 [PermissionCodes.QC_RISK_VIEW]；
 * 写操作仅质控 [PermissionCodes.QC_RISK_VIEW]。
 */
@RestController
@PreAuthorize("isAuthenticated()")
@RequestMapping("/api/qc/risk-cases")
class QcRiskCaseController(
	private val service: QcRiskService,
) {
	@GetMapping
	@PreAuthorize(
		"@authz.any('${PermissionCodes.CLINICAL_QC_RISK}', '${PermissionCodes.QC_RISK_VIEW}')",
	)
	fun list(
		@RequestParam(required = false) status: String?,
		@RequestParam(required = false) riskCode: String?,
	): ApiResult<List<QcRiskCaseVo>> {
		return ApiResult.ok(service.list(SecurityUsers.require(), status, riskCode))
	}

	@GetMapping("/{id}")
	@PreAuthorize(
		"@authz.any('${PermissionCodes.CLINICAL_QC_RISK}', '${PermissionCodes.QC_RISK_VIEW}')",
	)
	fun get(@PathVariable id: Long): ApiResult<QcRiskCaseVo> {
		return ApiResult.ok(service.get(SecurityUsers.require(), id))
	}

	@PostMapping("/{id}/clear")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_RISK_VIEW}')")
	fun clear(
		@PathVariable id: Long,
		@RequestBody(required = false) request: ClearQcRiskCaseRequest?,
	): ApiResult<Unit> {
		service.clear(SecurityUsers.require(), id, request ?: ClearQcRiskCaseRequest())
		return ApiResult.ok(message = "已转归")
	}

	@PostMapping("/{id}/cancel")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_RISK_VIEW}')")
	fun cancel(@PathVariable id: Long): ApiResult<Unit> {
		service.cancel(SecurityUsers.require(), id)
		return ApiResult.ok(message = "已取消")
	}

	@PostMapping("/{id}/clinical-measures/{itemId}/cancel")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_RISK_VIEW}')")
	fun cancelClinicalMeasure(
		@PathVariable id: Long,
		@PathVariable itemId: String,
	): ApiResult<Unit> {
		service.cancelClinicalMeasure(SecurityUsers.require(), id, itemId)
		return ApiResult.ok(message = "已取消临床措施")
	}

	@GetMapping("/{id}/tpl-items")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_RISK_VIEW}')")
	fun listTplItems(@PathVariable id: Long): ApiResult<List<QcRiskTplItemVo>> =
		ApiResult.ok(service.listAppendableTplItems(SecurityUsers.require(), id))

	@PostMapping("/{id}/measures/from-tpl")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_RISK_VIEW}')")
	fun appendFromTpl(
		@PathVariable id: Long,
		@RequestBody request: AppendQcRiskTplMeasureRequest,
	): ApiResult<AppendQcRiskTplMeasureResultVo> {
		val result = service.appendFromTpl(SecurityUsers.require(), id, request)
		return ApiResult.ok(result, message = result.message)
	}

	@PostMapping("/{id}/measures")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_RISK_VIEW}')")
	fun addMeasure(
		@PathVariable id: Long,
		@RequestBody request: SaveQcRiskMeasureRequest,
	): ApiResult<Long> {
		val mid = service.addMeasure(SecurityUsers.require(), id, request)
		return ApiResult.ok(mid, message = "自定义措施已添加")
	}

	@PutMapping("/{id}/measures/{measureId}")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_RISK_VIEW}')")
	fun updateMeasure(
		@PathVariable id: Long,
		@PathVariable measureId: Long,
		@RequestBody request: SaveQcRiskMeasureRequest,
	): ApiResult<Unit> {
		service.updateMeasure(SecurityUsers.require(), id, measureId, request)
		return ApiResult.ok(message = "措施已更新")
	}

	@DeleteMapping("/{id}/measures/{measureId}")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_RISK_VIEW}')")
	fun deleteMeasure(
		@PathVariable id: Long,
		@PathVariable measureId: Long,
	): ApiResult<Unit> {
		service.deleteMeasure(SecurityUsers.require(), id, measureId)
		return ApiResult.ok(message = "措施已删除")
	}
}
