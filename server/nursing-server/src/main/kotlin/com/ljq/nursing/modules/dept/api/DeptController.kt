package com.ljq.nursing.modules.dept.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.dept.api.dto.CreateDeptRequest
import com.ljq.nursing.modules.dept.api.dto.DeptVo
import com.ljq.nursing.modules.dept.api.dto.UpdateDeptRequest
import com.ljq.nursing.modules.dept.api.dto.UpdateDeptStatusRequest
import com.ljq.nursing.modules.dept.application.DeptService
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
import org.springframework.web.bind.annotation.RestController

/** 科室/病区维护。只读下拉见 /api/lookups/depts。 */
@RestController
@RequestMapping("/api")
@PreAuthorize("@authz.allow('${PermissionCodes.PLAT_ACCESS}')")
class DeptController(
	private val deptService: DeptService,
) {
	@GetMapping("/depts")
	fun list(): ApiResult<List<DeptVo>> {
		return ApiResult.ok(deptService.list())
	}

	@PostMapping("/depts")
	fun create(@Valid @RequestBody request: CreateDeptRequest): ApiResult<Long> {
		return ApiResult.ok(deptService.create(request, SecurityUsers.require()))
	}

	@PutMapping("/depts/{id}")
	fun update(@PathVariable id: Long, @Valid @RequestBody request: UpdateDeptRequest): ApiResult<Unit> {
		deptService.update(id, request, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	@PatchMapping("/depts/{id}/status")
	fun updateStatus(@PathVariable id: Long, @RequestBody request: UpdateDeptStatusRequest): ApiResult<Unit> {
		deptService.updateStatus(id, request.enabled, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	@DeleteMapping("/depts/{id}")
	fun delete(@PathVariable id: Long): ApiResult<Unit> {
		deptService.delete(id)
		return ApiResult.ok(message = "已删除")
	}
}
