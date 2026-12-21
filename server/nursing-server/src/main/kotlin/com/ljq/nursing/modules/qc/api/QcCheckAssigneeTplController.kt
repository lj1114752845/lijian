package com.ljq.nursing.modules.qc.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.qc.api.dto.QcCheckAssigneeTplVo
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckAssigneeTplRequest
import com.ljq.nursing.modules.qc.application.QcCheckAssigneeTplService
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
import org.springframework.web.bind.annotation.RestController

/** 质控检查病区+执行人模板。统一 [PermissionCodes.QC_CHECK_VIEW]。 */
@RestController
@PreAuthorize("isAuthenticated()")
@RequestMapping("/api/qc/check-assignee-tpls")
class QcCheckAssigneeTplController(
	private val service: QcCheckAssigneeTplService,
) {
	@GetMapping
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun list(): ApiResult<List<QcCheckAssigneeTplVo>> {
		return ApiResult.ok(service.list())
	}

	@GetMapping("/{id}")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun get(@PathVariable id: Long): ApiResult<QcCheckAssigneeTplVo> {
		return ApiResult.ok(service.get(id))
	}

	@PostMapping
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun create(@Valid @RequestBody request: SaveQcCheckAssigneeTplRequest): ApiResult<Long> {
		return ApiResult.ok(service.create(SecurityUsers.require(), request), message = "模板已保存")
	}

	@PutMapping("/{id}")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun update(
		@PathVariable id: Long,
		@Valid @RequestBody request: SaveQcCheckAssigneeTplRequest,
	): ApiResult<Unit> {
		service.update(SecurityUsers.require(), id, request)
		return ApiResult.ok(message = "模板已保存")
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun delete(@PathVariable id: Long): ApiResult<Unit> {
		service.delete(SecurityUsers.require(), id)
		return ApiResult.ok(message = "模板已删除")
	}
}
