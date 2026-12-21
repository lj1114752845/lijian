package com.ljq.nursing.modules.upload.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.upload.api.dto.UploadResourceVo
import com.ljq.nursing.modules.upload.application.UploadResourceService
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.http.MediaType
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile

@RestController
@RequestMapping("/api/upload-resources")
@PreAuthorize("isAuthenticated()")
class UploadResourceController(
	private val uploadResourceService: UploadResourceService,
) {
	@PostMapping(consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
	fun upload(
		@RequestParam category: String,
		@RequestParam("file") file: MultipartFile,
		@RequestParam(required = false) wardCode: String?,
		@RequestParam(required = false) fileName: String?,
	): ApiResult<UploadResourceVo> {
		return ApiResult.ok(
			uploadResourceService.upload(SecurityUsers.require(), category, file, wardCode, fileName),
			message = "已上传",
		)
	}

	@GetMapping
	fun list(
		@RequestParam category: String,
		@RequestParam(required = false) wardCode: String?,
	): ApiResult<List<UploadResourceVo>> {
		return ApiResult.ok(uploadResourceService.list(SecurityUsers.require(), category, wardCode))
	}

	@GetMapping("/by-url")
	fun getByUrl(@RequestParam url: String): ApiResult<UploadResourceVo> {
		return ApiResult.ok(uploadResourceService.getByUrl(SecurityUsers.require(), url))
	}

	@GetMapping("/{id}")
	fun get(@PathVariable id: String): ApiResult<UploadResourceVo> {
		return ApiResult.ok(uploadResourceService.get(SecurityUsers.require(), id))
	}

	@DeleteMapping("/by-url")
	fun deleteByUrl(@RequestParam url: String): ApiResult<Unit> {
		uploadResourceService.deleteByUrl(SecurityUsers.require(), url)
		return ApiResult.ok(message = "已删除")
	}

	@DeleteMapping("/{id}")
	fun delete(@PathVariable id: String): ApiResult<Unit> {
		uploadResourceService.delete(SecurityUsers.require(), id)
		return ApiResult.ok(message = "已删除")
	}
}
