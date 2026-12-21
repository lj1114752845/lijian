package com.ljq.nursing.modules.metadata.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.common.api.PageQuery
import com.ljq.nursing.common.api.PageResult
import com.ljq.nursing.modules.metadata.api.dto.CreateMetadataRequest
import com.ljq.nursing.modules.metadata.api.dto.MetadataVo
import com.ljq.nursing.modules.metadata.api.dto.UpdateMetadataRequest
import com.ljq.nursing.modules.metadata.api.dto.UpdateMetadataStatusRequest
import com.ljq.nursing.modules.metadata.application.MetadataService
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

/** 元数据维护。只读下拉见 /api/lookups/metadata。 */
@RestController
@RequestMapping("/api")
@PreAuthorize("@authz.allow('${PermissionCodes.PLAT_ACCESS}')")
class MetadataController(
	private val metadataService: MetadataService,
) {
	@GetMapping("/metadata")
	fun list(
		@RequestParam(required = false) page: Int?,
		@RequestParam(required = false) pageSize: Int?,
		@RequestParam(required = false) category: String?,
	): ApiResult<PageResult<MetadataVo>> {
		return ApiResult.ok(metadataService.list(category, PageQuery.of(page, pageSize)))
	}

	/** 类别下拉：库中 DISTINCT category（有数据才出现）。 */
	@GetMapping("/metadata/categories")
	fun listCategories(): ApiResult<List<String>> {
		return ApiResult.ok(metadataService.listCategories())
	}

	@PostMapping("/metadata")
	fun create(@Valid @RequestBody request: CreateMetadataRequest): ApiResult<Long> {
		return ApiResult.ok(metadataService.create(request, SecurityUsers.require()))
	}

	@PutMapping("/metadata/{id}")
	fun update(@PathVariable id: Long, @Valid @RequestBody request: UpdateMetadataRequest): ApiResult<Unit> {
		metadataService.update(id, request, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	@PatchMapping("/metadata/{id}/status")
	fun updateStatus(@PathVariable id: Long, @RequestBody request: UpdateMetadataStatusRequest): ApiResult<Unit> {
		metadataService.updateStatus(id, request.enabled, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	@DeleteMapping("/metadata/{id}")
	fun delete(@PathVariable id: Long): ApiResult<Unit> {
		metadataService.delete(id)
		return ApiResult.ok(message = "已删除")
	}
}
