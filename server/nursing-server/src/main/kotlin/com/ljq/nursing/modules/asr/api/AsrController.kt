package com.ljq.nursing.modules.asr.api

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.asr.api.dto.AsrFieldRequest
import com.ljq.nursing.modules.asr.api.dto.AsrVo
import com.ljq.nursing.modules.asr.application.AsrService
import org.springframework.http.MediaType
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile

@RestController
@RequestMapping("/api/asr")
@PreAuthorize("isAuthenticated()")
class AsrController(
	private val asrService: AsrService,
	private val objectMapper: ObjectMapper,
) {
	@PostMapping("/transcribe", consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
	fun transcribe(
		@RequestParam("audio") audio: MultipartFile,
		@RequestParam("fields") fields: String,
	): ApiResult<AsrVo> {
		return ApiResult.ok(asrService.transcribe(audio, parseFields(fields)))
	}

	private fun parseFields(raw: String): List<AsrFieldRequest> {
		if (raw.isBlank()) throw BizException.badRequest("fields 不能为空")
		return try {
			objectMapper.readValue(raw, object : TypeReference<List<AsrFieldRequest>>() {})
		} catch (ex: Exception) {
			throw BizException.badRequest("fields 不是合法的 JSON 数组")
		}
	}
}
