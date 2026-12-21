package com.ljq.nursing.modules.user.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.user.api.dto.CreatePermissionRequest
import com.ljq.nursing.modules.user.api.dto.PermissionRowVo
import com.ljq.nursing.modules.user.api.dto.UpdatePermissionRequest
import com.ljq.nursing.modules.user.api.dto.UpdatePermissionStatusRequest
import com.ljq.nursing.modules.user.application.RbacService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import jakarta.validation.Valid
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * 权限点维护。只读下拉见 /api/lookups/permissions。
 * 可选 domain=CLINICAL|QC|PLAT；平台不传 domain 时看全部。
 */
@RestController
@RequestMapping("/api")
@PreAuthorize("@authz.allow('${PermissionCodes.PLAT_ACCESS}')")
class PermissionController(
	private val rbacService: RbacService,
) {
	@GetMapping("/permissions")
	fun list(@RequestParam(required = false) domain: String?): ApiResult<List<PermissionRowVo>> {
		return ApiResult.ok(rbacService.listPermissions(domain))
	}

	@PostMapping("/permissions")
	fun create(@Valid @RequestBody request: CreatePermissionRequest): ApiResult<Long> {
		return ApiResult.ok(rbacService.createPermission(request, SecurityUsers.require()))
	}

	@PutMapping("/permissions/{id}")
	fun update(@PathVariable id: Long, @Valid @RequestBody request: UpdatePermissionRequest): ApiResult<Unit> {
		rbacService.updatePermission(id, request, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	@PatchMapping("/permissions/{id}/status")
	fun updateStatus(@PathVariable id: Long, @RequestBody request: UpdatePermissionStatusRequest): ApiResult<Unit> {
		rbacService.updatePermissionStatus(id, request.enabled, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	@DeleteMapping("/permissions/{id}")
	fun delete(@PathVariable id: Long): ApiResult<Unit> {
		rbacService.deletePermission(id)
		return ApiResult.ok(message = "已删除")
	}
}
