package com.ljq.nursing.modules.care.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.care.api.dto.CareRulePayload
import com.ljq.nursing.modules.care.api.dto.CareRuleRowVo
import com.ljq.nursing.modules.care.api.dto.CareRuleStatusPayload
import com.ljq.nursing.modules.care.api.dto.CareTplLookupVo
import com.ljq.nursing.modules.care.application.CareRuleService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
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

/** 护理计划规则维护（实施配置）。 */
@RestController
@RequestMapping("/api/care-rules")
@PreAuthorize("@authz.allow('${PermissionCodes.PLAT_ACCESS}')")
class CareRuleController(
	private val service: CareRuleService,
) {
	@GetMapping
	fun list(@RequestParam(required = false) sourceType: String?): ApiResult<List<CareRuleRowVo>> =
		ApiResult.ok(service.list(sourceType))

	@GetMapping("/templates")
	fun templates(): ApiResult<List<CareTplLookupVo>> = ApiResult.ok(service.listTplLookups())

	@PostMapping
	fun create(@RequestBody body: CareRulePayload): ApiResult<String> {
		service.create(body, SecurityUsers.require())
		return ApiResult.ok(body.code!!.trim())
	}

	@PutMapping("/{code}")
	fun update(@PathVariable code: String, @RequestBody body: CareRulePayload): ApiResult<Unit> {
		service.update(code, body, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	@PatchMapping("/{code}/status")
	fun status(@PathVariable code: String, @RequestBody body: CareRuleStatusPayload): ApiResult<Unit> {
		service.updateStatus(code, body.enabled, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	@DeleteMapping("/{code}")
	fun delete(@PathVariable code: String): ApiResult<Unit> {
		service.delete(code)
		return ApiResult.ok(message = "已删除")
	}
}
