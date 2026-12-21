package com.ljq.nursing.modules.handover.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.handover.api.dto.HandPatientModelRuleVo
import com.ljq.nursing.modules.handover.api.dto.HandPatientModelVo
import com.ljq.nursing.modules.handover.api.dto.UpsertHandPatientModelRequest
import com.ljq.nursing.modules.handover.api.dto.UpsertHandPatientModelRuleRequest
import com.ljq.nursing.modules.handover.application.HandPatientModelManageService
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

/** 系统平台：交班病人填写模型与匹配规则。 */
@RestController
@RequestMapping("/api/handover")
@PreAuthorize("@authz.allow('${PermissionCodes.PLAT_ACCESS}')")
class HandPatientModelManageController(
	private val service: HandPatientModelManageService,
) {
	@GetMapping("/patient-models")
	fun listModels(): ApiResult<List<HandPatientModelVo>> = ApiResult.ok(service.listModels())

	@PostMapping("/patient-models")
	fun createModel(@Valid @RequestBody body: UpsertHandPatientModelRequest): ApiResult<HandPatientModelVo> =
		ApiResult.ok(service.createModel(SecurityUsers.require(), body), message = "已创建模型")

	@PutMapping("/patient-models/{id}")
	fun updateModel(
		@PathVariable id: Long,
		@Valid @RequestBody body: UpsertHandPatientModelRequest,
	): ApiResult<HandPatientModelVo> =
		ApiResult.ok(service.updateModel(SecurityUsers.require(), id, body), message = "已保存模型")

	@DeleteMapping("/patient-models/{id}")
	fun deleteModel(@PathVariable id: Long): ApiResult<Unit> {
		service.deleteModel(id)
		return ApiResult.ok(message = "已删除模型")
	}

	@GetMapping("/patient-model-rules")
	fun listRules(
		@RequestParam(required = false) wardCode: String?,
	): ApiResult<List<HandPatientModelRuleVo>> = ApiResult.ok(service.listRules(wardCode))

	@PostMapping("/patient-model-rules")
	fun createRule(@Valid @RequestBody body: UpsertHandPatientModelRuleRequest): ApiResult<HandPatientModelRuleVo> =
		ApiResult.ok(service.createRule(SecurityUsers.require(), body), message = "已创建规则")

	@PutMapping("/patient-model-rules/{id}")
	fun updateRule(
		@PathVariable id: Long,
		@Valid @RequestBody body: UpsertHandPatientModelRuleRequest,
	): ApiResult<HandPatientModelRuleVo> =
		ApiResult.ok(service.updateRule(SecurityUsers.require(), id, body), message = "已保存规则")

	@DeleteMapping("/patient-model-rules/{id}")
	fun deleteRule(@PathVariable id: Long): ApiResult<Unit> {
		service.deleteRule(id)
		return ApiResult.ok(message = "已删除规则")
	}
}
