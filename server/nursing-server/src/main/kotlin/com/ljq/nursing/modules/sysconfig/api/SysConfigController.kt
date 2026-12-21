package com.ljq.nursing.modules.sysconfig.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.common.api.PageQuery
import com.ljq.nursing.common.api.PageResult
import com.ljq.nursing.modules.sysconfig.api.dto.CreateSysConfigRequest
import com.ljq.nursing.modules.sysconfig.api.dto.SysConfigVo
import com.ljq.nursing.modules.sysconfig.api.dto.UpdateSysConfigRequest
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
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

/** 系统配置维护（程序业务参数；字典仍走元数据）。 */
@RestController
@RequestMapping("/api")
@PreAuthorize("@authz.allow('${PermissionCodes.PLAT_ACCESS}')")
class SysConfigController(
	private val service: SysConfigService,
) {
	@GetMapping("/sys-config")
	fun list(
		@RequestParam(required = false) page: Int?,
		@RequestParam(required = false) pageSize: Int?,
		@RequestParam(required = false) group: String?,
	): ApiResult<PageResult<SysConfigVo>> =
		ApiResult.ok(service.list(group, PageQuery.of(page, pageSize)))

	@GetMapping("/sys-config/groups")
	fun listGroups(): ApiResult<List<String>> = ApiResult.ok(service.listGroups())

	@PostMapping("/sys-config")
	fun create(@Valid @RequestBody request: CreateSysConfigRequest): ApiResult<Unit> {
		service.create(request, SecurityUsers.require())
		return ApiResult.ok(message = "已新增")
	}

	@DeleteMapping("/sys-config/{id}")
	fun delete(@PathVariable id: Long): ApiResult<Unit> {
		service.delete(id)
		return ApiResult.ok(message = "已删除")
	}

	@PutMapping("/sys-config/{id}")
	fun update(
		@PathVariable id: Long,
		@Valid @RequestBody request: UpdateSysConfigRequest,
	): ApiResult<Unit> {
		service.update(id, request, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}
}
