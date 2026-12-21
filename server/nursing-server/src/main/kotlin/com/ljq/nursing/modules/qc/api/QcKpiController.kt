package com.ljq.nursing.modules.qc.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.qc.api.dto.AdjustQcKpiValueRequest
import com.ljq.nursing.modules.qc.api.dto.EnsureQcKpiPeriodRequest
import com.ljq.nursing.modules.qc.api.dto.QcKpiAlertVo
import com.ljq.nursing.modules.qc.api.dto.QcKpiIndicatorVo
import com.ljq.nursing.modules.qc.api.dto.QcKpiPeriodVo
import com.ljq.nursing.modules.qc.api.dto.QcKpiTargetVo
import com.ljq.nursing.modules.qc.api.dto.UpsertQcKpiIndicatorRequest
import com.ljq.nursing.modules.qc.api.dto.UpsertQcKpiTargetRequest
import com.ljq.nursing.modules.qc.application.QcKpiService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import jakarta.validation.Valid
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
 * 质量敏感指标：质控核算确认；护理端只读「已确认超标」关注。
 */
@RestController
@PreAuthorize("isAuthenticated()")
@RequestMapping("/api/qc/kpi")
class QcKpiController(
	private val service: QcKpiService,
) {
	/** 指标目录：质控只读（可含停用）；增删改仅平台 plat:access。 */
	@GetMapping("/indicators")
	@PreAuthorize(
		"@authz.allow('${PermissionCodes.QC_KPI_VIEW}') or @authz.allow('${PermissionCodes.PLAT_ACCESS}')",
	)
	fun indicators(
		@RequestParam(required = false, defaultValue = "false") includeDisabled: Boolean,
	): ApiResult<List<QcKpiIndicatorVo>> {
		return ApiResult.ok(service.listIndicators(SecurityUsers.require(), includeDisabled = includeDisabled))
	}

	@PutMapping("/indicators")
	@PreAuthorize("@authz.allow('${PermissionCodes.PLAT_ACCESS}')")
	fun upsertIndicator(@RequestBody request: UpsertQcKpiIndicatorRequest): ApiResult<Unit> {
		service.upsertIndicator(SecurityUsers.require(), request)
		return ApiResult.ok(message = "公式已保存")
	}

	@DeleteMapping("/indicators/{code}")
	@PreAuthorize("@authz.allow('${PermissionCodes.PLAT_ACCESS}')")
	fun deleteIndicator(@PathVariable code: String): ApiResult<Unit> {
		service.deleteIndicator(SecurityUsers.require(), code)
		return ApiResult.ok(message = "已删除")
	}

	@GetMapping("/periods")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_KPI_VIEW}')")
	fun listPeriods(
		@RequestParam(required = false) periodType: String?,
		@RequestParam(required = false) periodKey: String?,
	): ApiResult<List<QcKpiPeriodVo>> {
		return ApiResult.ok(service.listPeriods(SecurityUsers.require(), periodType, periodKey))
	}

	@PostMapping("/periods")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_KPI_MANAGE}')")
	fun ensurePeriod(@Valid @RequestBody request: EnsureQcKpiPeriodRequest): ApiResult<Long> {
		return ApiResult.ok(service.ensurePeriod(SecurityUsers.require(), request), message = "已生成/刷新周期")
	}

	@GetMapping("/periods/{id}")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_KPI_VIEW}')")
	fun getPeriod(@PathVariable id: Long): ApiResult<QcKpiPeriodVo> {
		return ApiResult.ok(service.getPeriod(SecurityUsers.require(), id))
	}

	@PostMapping("/periods/{id}/recalc")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_KPI_MANAGE}')")
	fun recalc(@PathVariable id: Long): ApiResult<Unit> {
		service.recalc(SecurityUsers.require(), id)
		return ApiResult.ok(message = "已重新核算")
	}

	@PutMapping("/periods/{id}/values/{indicatorCode}")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_KPI_MANAGE}')")
	fun adjustValue(
		@PathVariable id: Long,
		@PathVariable indicatorCode: String,
		@RequestBody request: AdjustQcKpiValueRequest,
	): ApiResult<Unit> {
		service.adjustValue(SecurityUsers.require(), id, indicatorCode, request)
		return ApiResult.ok(message = "已调整")
	}

	@PostMapping("/periods/{id}/confirm")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_KPI_MANAGE}')")
	fun confirm(@PathVariable id: Long): ApiResult<Unit> {
		service.confirm(SecurityUsers.require(), id)
		return ApiResult.ok(message = "已确认发布")
	}

	@PostMapping("/periods/{id}/reopen")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_KPI_MANAGE}')")
	fun reopen(@PathVariable id: Long): ApiResult<Unit> {
		service.reopen(SecurityUsers.require(), id)
		return ApiResult.ok(message = "已重开为草稿")
	}

	@GetMapping("/targets")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_KPI_VIEW}')")
	fun listTargets(): ApiResult<List<QcKpiTargetVo>> {
		return ApiResult.ok(service.listTargets(SecurityUsers.require()))
	}

	@PutMapping("/targets")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_KPI_MANAGE}')")
	fun upsertTarget(@RequestBody request: UpsertQcKpiTargetRequest): ApiResult<Unit> {
		service.upsertTarget(SecurityUsers.require(), request)
		return ApiResult.ok(message = "目标已保存")
	}

	/** 护理：已确认且超标的指标关注（按数据范围病区）。 */
	@GetMapping("/alerts/mine")
	@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_QC_KPI}')")
	fun myAlerts(): ApiResult<List<QcKpiAlertVo>> {
		return ApiResult.ok(service.listAlertsForWard(SecurityUsers.require()))
	}
}
