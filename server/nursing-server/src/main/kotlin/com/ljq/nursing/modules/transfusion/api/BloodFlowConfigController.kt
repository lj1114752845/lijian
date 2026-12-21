package com.ljq.nursing.modules.transfusion.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.transfusion.api.dto.BloodFlowStepUpsertRequest
import com.ljq.nursing.modules.transfusion.api.dto.BloodFlowStepVo
import com.ljq.nursing.modules.transfusion.application.BloodFlowConfigService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/blood/flow-steps")
@PreAuthorize("@authz.allow('${PermissionCodes.PLAT_ACCESS}')")
class BloodFlowConfigController(
	private val service: BloodFlowConfigService,
) {
	@GetMapping
	fun list(
		@RequestParam(defaultValue = "BLOOD") category: String,
		@RequestParam(defaultValue = "1") flowVersion: Int,
	): ApiResult<List<BloodFlowStepVo>> =
		ApiResult.ok(service.list(category, flowVersion))

	@PostMapping
	fun upsert(@RequestBody body: BloodFlowStepUpsertRequest): ApiResult<BloodFlowStepVo> =
		ApiResult.ok(service.upsert(body, AuditActor.of(SecurityUsers.require())), message = "已保存流程步骤")

	/** 新增走 upsert（动态 action 不存在即新建）；删除按主键。 */
	@DeleteMapping("/{id}")
	fun delete(@PathVariable id: String): ApiResult<Boolean> {
		service.delete(id)
		return ApiResult.ok(true, message = "已删除流程步骤")
	}
}
