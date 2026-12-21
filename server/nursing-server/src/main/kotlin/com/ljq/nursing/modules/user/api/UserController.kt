package com.ljq.nursing.modules.user.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.common.api.PageQuery
import com.ljq.nursing.common.api.PageResult
import com.ljq.nursing.modules.user.api.dto.CreateUserRequest
import com.ljq.nursing.modules.user.api.dto.UpdateRolesRequest
import com.ljq.nursing.modules.user.api.dto.UpdateStatusRequest
import com.ljq.nursing.modules.user.api.dto.UpdateUserProfileRequest
import com.ljq.nursing.modules.user.api.dto.UserRowVo
import com.ljq.nursing.modules.user.application.UserService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import jakarta.validation.Valid
import org.springframework.security.access.prepost.PreAuthorize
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
 * 分端人员维护。列表/新建须带 accountRealm；写操作校验目标账号归属与操作人维护权。
 * 角色/权限点仍在平台 [RoleController]/[PermissionController]。
 */
@RestController
@RequestMapping("/api")
@PreAuthorize(
	"@authz.allow('${PermissionCodes.CLINICAL_USER_MANAGE}') or " +
		"@authz.allow('${PermissionCodes.QC_USER_MANAGE}') or " +
		"@authz.allow('${PermissionCodes.PLAT_ACCESS}')",
)
class UserController(
	private val userService: UserService,
) {
	/** GET /api/users?accountRealm=CLINICAL|QC|PLAT&page=&pageSize=&deptId=&wardId=&name=&roleId=&noWardScope= */
	@GetMapping("/users")
	fun list(
		@RequestParam accountRealm: String,
		@RequestParam(required = false) page: Int?,
		@RequestParam(required = false) pageSize: Int?,
		@RequestParam(required = false) deptId: Long?,
		@RequestParam(required = false) wardId: Long?,
		@RequestParam(required = false) name: String?,
		@RequestParam(required = false) roleId: Long?,
		@RequestParam(required = false) noWardScope: Boolean?,
	): ApiResult<PageResult<UserRowVo>> {
		return ApiResult.ok(
			userService.list(
				accountRealm = accountRealm,
				deptId = deptId,
				wardId = wardId,
				name = name,
				pageQuery = PageQuery.of(page, pageSize),
				operator = SecurityUsers.require(),
				noWardScope = noWardScope == true,
				roleId = roleId,
			),
		)
	}

	/** POST /api/users ，body 是 JSON。 */
	@PostMapping("/users")
	fun create(@Valid @RequestBody request: CreateUserRequest): ApiResult<Long> {
		return ApiResult.ok(userService.create(request, SecurityUsers.require()))
	}

	@PatchMapping("/users/{id}/status")
	fun updateStatus(
		@PathVariable id: Long,
		@RequestBody request: UpdateStatusRequest,
	): ApiResult<Unit> {
		userService.updateStatus(id, request.status, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	@PutMapping("/users/{id}/roles")
	fun updateRoles(
		@PathVariable id: Long,
		@RequestBody request: UpdateRolesRequest,
	): ApiResult<Unit> {
		userService.updateRoles(id, request.roleIds, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	/** 维护账户信息（姓名、默认科室/病区） */
	@PutMapping("/users/{id}/profile")
	fun updateProfile(
		@PathVariable id: Long,
		@Valid @RequestBody request: UpdateUserProfileRequest,
	): ApiResult<UserRowVo> {
		return ApiResult.ok(userService.updateProfile(id, request, SecurityUsers.require()))
	}

	/** 将指定账号密码重置为工号@0315；成功后该用户其它端需重新登录 */
	@PutMapping("/users/{id}/password")
	fun resetPassword(@PathVariable id: Long): ApiResult<Unit> {
		userService.resetPassword(id, SecurityUsers.require())
		return ApiResult.ok(message = "密码已重置")
	}
}
