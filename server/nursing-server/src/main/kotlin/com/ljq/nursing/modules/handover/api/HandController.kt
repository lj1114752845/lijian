package com.ljq.nursing.modules.handover.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.handover.api.dto.CreateHandShiftRequest
import com.ljq.nursing.modules.handover.api.dto.HandFocusVo
import com.ljq.nursing.modules.handover.api.dto.HandSaveAllResultVo
import com.ljq.nursing.modules.handover.api.dto.HandSaveResultVo
import com.ljq.nursing.modules.handover.api.dto.HandShiftDetailVo
import com.ljq.nursing.modules.handover.api.dto.HandShiftSummaryVo
import com.ljq.nursing.modules.handover.api.dto.HandShiftTplVo
import com.ljq.nursing.modules.handover.api.dto.ResolvedHandShiftTplVo
import com.ljq.nursing.modules.handover.api.dto.SaveHandShiftRequest
import com.ljq.nursing.modules.handover.api.dto.UpdateHandPatientRequest
import com.ljq.nursing.modules.handover.api.dto.UpdateHandShiftRequest
import com.ljq.nursing.modules.handover.api.dto.UpsertHandShiftTplRequest
import com.ljq.nursing.modules.handover.application.HandService
import com.ljq.nursing.modules.handover.application.template.HandShiftTemplateService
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

@RestController
@PreAuthorize("isAuthenticated()")
@RequestMapping("/api/handover")
class HandController(
	private val handService: HandService,
	private val templateService: HandShiftTemplateService,
) {
	@GetMapping("/wards")
	@PreAuthorize("@authz.allow('${PermissionCodes.HANDOVER_VIEW}')")
	fun listWards(): ApiResult<List<com.ljq.nursing.modules.bed.api.dto.BedWardVo>> {
		return ApiResult.ok(handService.listWards(SecurityUsers.require()))
	}

	/** 交班页：解析后的班次 + 当前班建议 */
	@GetMapping("/shift-templates/resolved")
	@PreAuthorize("@authz.allow('${PermissionCodes.HANDOVER_VIEW}')")
	fun resolvedTemplates(@RequestParam wardCode: String): ApiResult<ResolvedHandShiftTplVo> {
		return ApiResult.ok(templateService.resolveShiftTemplates(SecurityUsers.require(), wardCode))
	}

	@GetMapping("/shift-templates")
	@PreAuthorize("@authz.any('${PermissionCodes.HANDOVER_CONFIG}', '${PermissionCodes.HANDOVER_VIEW}')")
	fun listTemplates(
		@RequestParam scope: String,
		@RequestParam(required = false) wardCode: String?,
	): ApiResult<List<HandShiftTplVo>> {
		return ApiResult.ok(templateService.listTemplatesRaw(SecurityUsers.require(), scope, wardCode))
	}

	@PostMapping("/shift-templates")
	@PreAuthorize("@authz.allow('${PermissionCodes.HANDOVER_CONFIG}')")
	fun createTemplate(@Valid @RequestBody body: UpsertHandShiftTplRequest): ApiResult<HandShiftTplVo> {
		return ApiResult.ok(templateService.createTemplate(SecurityUsers.require(), body))
	}

	@PutMapping("/shift-templates/{id}")
	@PreAuthorize("@authz.allow('${PermissionCodes.HANDOVER_CONFIG}')")
	fun updateTemplate(
		@PathVariable id: Long,
		@Valid @RequestBody body: UpsertHandShiftTplRequest,
	): ApiResult<HandShiftTplVo> {
		return ApiResult.ok(templateService.updateTemplate(SecurityUsers.require(), id, body))
	}

	@DeleteMapping("/shift-templates/{id}")
	@PreAuthorize("@authz.allow('${PermissionCodes.HANDOVER_CONFIG}')")
	fun deleteTemplate(@PathVariable id: Long): ApiResult<Unit> {
		templateService.deleteTemplate(SecurityUsers.require(), id)
		return ApiResult.ok()
	}

	@DeleteMapping("/shift-templates/ward")
	@PreAuthorize("@authz.allow('${PermissionCodes.HANDOVER_CONFIG}')")
	fun clearWardTemplates(@RequestParam wardCode: String): ApiResult<Unit> {
		templateService.clearWardTemplates(SecurityUsers.require(), wardCode)
		return ApiResult.ok()
	}

	@GetMapping("/shifts")
	@PreAuthorize("@authz.allow('${PermissionCodes.HANDOVER_VIEW}')")
	fun listShifts(
		@RequestParam wardCode: String,
		@RequestParam date: String,
	): ApiResult<List<HandShiftSummaryVo>> {
		return ApiResult.ok(handService.listShifts(SecurityUsers.require(), wardCode, date))
	}

	@GetMapping("/shifts/{id}")
	@PreAuthorize("@authz.allow('${PermissionCodes.HANDOVER_VIEW}')")
	fun detail(@PathVariable id: Long): ApiResult<HandShiftDetailVo> {
		return ApiResult.ok(handService.getDetail(SecurityUsers.require(), id))
	}

	@PostMapping("/shifts")
	@PreAuthorize("@authz.allow('${PermissionCodes.HANDOVER_VIEW}')")
	fun create(@Valid @RequestBody body: CreateHandShiftRequest): ApiResult<HandShiftDetailVo> {
		return ApiResult.ok(handService.createDraft(SecurityUsers.require(), body))
	}

	@PutMapping("/shifts/{id}")
	@PreAuthorize("@authz.allow('${PermissionCodes.HANDOVER_VIEW}')")
	fun updateSummary(
		@PathVariable id: Long,
		@RequestBody body: UpdateHandShiftRequest,
	): ApiResult<HandSaveResultVo> {
		return ApiResult.ok(handService.updateSummary(SecurityUsers.require(), id, body))
	}

	@PutMapping("/shifts/{shiftId}/patients/{patientId}")
	@PreAuthorize("@authz.allow('${PermissionCodes.HANDOVER_VIEW}')")
	fun updatePatient(
		@PathVariable shiftId: Long,
		@PathVariable patientId: Long,
		@RequestBody body: UpdateHandPatientRequest,
	): ApiResult<HandSaveResultVo> {
		return ApiResult.ok(handService.updatePatient(SecurityUsers.require(), shiftId, patientId, body))
	}

	/** 保存本班：综述 + 改动过的病人行 */
	@PostMapping("/shifts/{id}/save")
	@PreAuthorize("@authz.allow('${PermissionCodes.HANDOVER_VIEW}')")
	fun saveAll(
		@PathVariable id: Long,
		@RequestBody body: SaveHandShiftRequest,
	): ApiResult<HandSaveAllResultVo> {
		return ApiResult.ok(handService.saveShift(SecurityUsers.require(), id, body))
	}

	@GetMapping("/shifts/{id}/focus")
	@PreAuthorize("@authz.allow('${PermissionCodes.HANDOVER_VIEW}')")
	fun focus(@PathVariable id: Long): ApiResult<HandFocusVo> {
		return ApiResult.ok(handService.getFocus(SecurityUsers.require(), id))
	}

	@PostMapping("/shifts/{id}/focus/refresh")
	@PreAuthorize("@authz.allow('${PermissionCodes.HANDOVER_VIEW}')")
	fun refreshFocus(@PathVariable id: Long): ApiResult<HandFocusVo> {
		return ApiResult.ok(handService.refreshFocus(SecurityUsers.require(), id))
	}

	@PostMapping("/shifts/{id}/submit")
	@PreAuthorize("@authz.allow('${PermissionCodes.HANDOVER_VIEW}')")
	fun submit(@PathVariable id: Long): ApiResult<HandShiftDetailVo> {
		return ApiResult.ok(handService.submit(SecurityUsers.require(), id))
	}

	@PostMapping("/shifts/{id}/accept")
	@PreAuthorize("@authz.allow('${PermissionCodes.HANDOVER_VIEW}')")
	fun accept(@PathVariable id: Long): ApiResult<HandShiftDetailVo> {
		return ApiResult.ok(handService.accept(SecurityUsers.require(), id))
	}

	@PostMapping("/shifts/{id}/cancel")
	@PreAuthorize("@authz.allow('${PermissionCodes.HANDOVER_VIEW}')")
	fun cancel(@PathVariable id: Long): ApiResult<Unit> {
		handService.cancel(SecurityUsers.require(), id)
		return ApiResult.ok()
	}
}
