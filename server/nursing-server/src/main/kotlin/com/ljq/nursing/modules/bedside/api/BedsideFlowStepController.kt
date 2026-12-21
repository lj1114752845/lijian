package com.ljq.nursing.modules.bedside.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.bedside.api.dto.BedsideFlowStepUpsertRequest
import com.ljq.nursing.modules.bedside.api.dto.BedsideFlowStepVo
import com.ljq.nursing.modules.bedside.application.BedsideFlowConfigService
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

/** 系统平台：床旁流程步骤维护（按流程/版本，全院唯一一套）。 */
@RestController
@RequestMapping("/api/bedside/flow-steps")
@PreAuthorize("@authz.allow('${PermissionCodes.PLAT_ACCESS}')")
class BedsideFlowStepController(
	private val service: BedsideFlowConfigService,
) {
	@GetMapping
	fun list(
		@RequestParam(required = false) category: String?,
		@RequestParam(required = false) flowVersion: Int?,
	): ApiResult<List<BedsideFlowStepVo>> =
		ApiResult.ok(service.listForMaintain(category, flowVersion))

	@PostMapping
	fun upsert(@RequestBody body: BedsideFlowStepUpsertRequest): ApiResult<BedsideFlowStepVo> =
		ApiResult.ok(service.upsert(body, AuditActor.of(SecurityUsers.require())), message = "已保存")

	@DeleteMapping("/{id}")
	fun delete(@PathVariable id: String): ApiResult<Unit> {
		service.delete(id)
		return ApiResult.ok(message = "已删除")
	}
}
