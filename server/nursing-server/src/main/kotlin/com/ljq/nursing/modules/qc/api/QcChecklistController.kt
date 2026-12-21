package com.ljq.nursing.modules.qc.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.qc.api.dto.QcChecklistVo
import com.ljq.nursing.modules.qc.api.dto.SaveQcChecklistRequest
import com.ljq.nursing.modules.qc.application.QcCheckService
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

/** 质控检查表模板。统一 [PermissionCodes.QC_CHECK_VIEW]。 */
@RestController
@PreAuthorize("isAuthenticated()")
@RequestMapping("/api/qc/checklists")
class QcChecklistController(
	private val service: QcCheckService,
) {
	@GetMapping
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun list(@RequestParam(required = false) enabledOnly: Boolean?): ApiResult<List<QcChecklistVo>> {
		return ApiResult.ok(service.listChecklists(enabledOnly))
	}

	@GetMapping("/{id}")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun get(@PathVariable id: Long): ApiResult<QcChecklistVo> {
		return ApiResult.ok(service.getChecklist(id))
	}

	@PostMapping
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun create(@Valid @RequestBody request: SaveQcChecklistRequest): ApiResult<Long> {
		return ApiResult.ok(service.createChecklist(SecurityUsers.require(), request), message = "检查表已创建")
	}

	@PutMapping("/{id}")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun update(
		@PathVariable id: Long,
		@Valid @RequestBody request: SaveQcChecklistRequest,
	): ApiResult<Unit> {
		service.updateChecklist(SecurityUsers.require(), id, request)
		return ApiResult.ok(message = "检查表已保存")
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun delete(@PathVariable id: Long): ApiResult<Unit> {
		service.deleteChecklist(SecurityUsers.require(), id)
		return ApiResult.ok(message = "检查表已删除")
	}
}
