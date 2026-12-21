package com.ljq.nursing.modules.apprelease.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.apprelease.api.dto.AppReleaseVo
import com.ljq.nursing.modules.apprelease.api.dto.UpsertAppReleaseRequest
import com.ljq.nursing.modules.apprelease.application.AppReleaseService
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

/** 系统平台：移动端版本发布维护。 */
@RestController
@RequestMapping("/api/app-releases")
@PreAuthorize("@authz.allow('${PermissionCodes.PLAT_ACCESS}')")
class AppReleaseController(
	private val service: AppReleaseService,
) {
	@GetMapping
	fun list(): ApiResult<List<AppReleaseVo>> =
		ApiResult.ok(service.list(SecurityUsers.require()))

	@PostMapping
	fun create(@RequestBody request: UpsertAppReleaseRequest): ApiResult<Long> =
		ApiResult.ok(service.create(SecurityUsers.require(), request), message = "已创建")

	@PutMapping("/{id}")
	fun update(
		@PathVariable id: Long,
		@RequestBody request: UpsertAppReleaseRequest,
	): ApiResult<Unit> {
		service.update(SecurityUsers.require(), id, request)
		return ApiResult.ok(message = "已保存")
	}

	@PostMapping("/{id}/publish")
	fun publish(
		@PathVariable id: Long,
		@RequestParam(defaultValue = "true") published: Boolean,
	): ApiResult<Unit> {
		service.publish(SecurityUsers.require(), id, published)
		return ApiResult.ok(message = if (published) "已发布" else "已下架")
	}

	@DeleteMapping("/{id}")
	fun delete(@PathVariable id: Long): ApiResult<Unit> {
		service.delete(SecurityUsers.require(), id)
		return ApiResult.ok(message = "已删除")
	}
}
