package com.ljq.nursing.modules.user.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.user.api.dto.CreateRoleRequest
import com.ljq.nursing.modules.user.api.dto.RoleVo
import com.ljq.nursing.modules.user.api.dto.UpdateRolePermissionsRequest
import com.ljq.nursing.modules.user.api.dto.UpdateRoleRequest
import com.ljq.nursing.modules.user.api.dto.UpdateRoleStatusRequest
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
 * 角色维护（平台三分域）。只读下拉见 /api/lookups/roles、/api/lookups/permissions。
 */
@RestController
@RequestMapping("/api")
@PreAuthorize("@authz.allow('${PermissionCodes.PLAT_ACCESS}')")
class RoleController(
	private val rbacService: RbacService,
) {
	@GetMapping("/roles")
	fun list(@RequestParam(required = false) domain: String?): ApiResult<List<RoleVo>> {
		return ApiResult.ok(rbacService.listRoles(domain))
	}

	@PostMapping("/roles")
	fun create(@Valid @RequestBody request: CreateRoleRequest): ApiResult<Long> {
		return ApiResult.ok(rbacService.createRole(request, SecurityUsers.require()))
	}

	@PutMapping("/roles/{id}")
	fun update(@PathVariable id: Long, @Valid @RequestBody request: UpdateRoleRequest): ApiResult<Unit> {
		rbacService.updateRole(id, request, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	@PatchMapping("/roles/{id}/status")
	fun updateStatus(@PathVariable id: Long, @RequestBody request: UpdateRoleStatusRequest): ApiResult<Unit> {
		rbacService.updateRoleStatus(id, request.enabled, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	@PutMapping("/roles/{id}/permissions")
	fun updatePermissions(@PathVariable id: Long, @RequestBody request: UpdateRolePermissionsRequest): ApiResult<Unit> {
		rbacService.updateRolePermissions(id, request.permissionIds, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	@DeleteMapping("/roles/{id}")
	fun delete(@PathVariable id: Long): ApiResult<Unit> {
		rbacService.deleteRole(id)
		return ApiResult.ok(message = "已删除")
	}
}
