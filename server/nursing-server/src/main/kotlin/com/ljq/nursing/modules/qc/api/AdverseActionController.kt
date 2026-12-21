package com.ljq.nursing.modules.qc.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.qc.api.dto.AdverseActionTodoVo
import com.ljq.nursing.modules.qc.api.dto.CompleteAdverseActionRequest
import com.ljq.nursing.modules.qc.application.AdverseEventService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * 整改措施待办：护理「我的」与质控工作台同源（lmn_qc_adverse_action）。
 */
@RestController
@PreAuthorize("isAuthenticated()")
@RequestMapping("/api/qc/adverse-actions")
class AdverseActionController(
	private val service: AdverseEventService,
) {
	/** 护理质控任务：指派给当前工号的 OPEN + DONE（整件做完 / 结案后仍可见）。 */
	@GetMapping("/mine")
	@PreAuthorize(
		"@authz.any('${PermissionCodes.CLINICAL_QC_ADVERSE}', '${PermissionCodes.QC_ADVERSE_VIEW}')",
	)
	fun mine(): ApiResult<List<AdverseActionTodoVo>> {
		return ApiResult.ok(service.listMyOpenActions(SecurityUsers.require()))
	}

	/** 质控工作台：数据范围内待完成措施。 */
	@GetMapping("/pending")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_ADVERSE_VIEW}')")
	fun pending(): ApiResult<List<AdverseActionTodoVo>> {
		return ApiResult.ok(service.listPendingOpenActions(SecurityUsers.require()))
	}

	/** 责任人自助完成（护理台账或质控查看权；服务层仍校验责任人）。 */
	@PostMapping("/{actionId}/complete")
	@PreAuthorize(
		"@authz.any('${PermissionCodes.CLINICAL_QC_ADVERSE}', '${PermissionCodes.QC_ADVERSE_VIEW}')",
	)
	fun completeMine(
		@PathVariable actionId: Long,
		@RequestBody(required = false) request: CompleteAdverseActionRequest?,
	): ApiResult<Unit> {
		service.completeMyAction(
			SecurityUsers.require(),
			actionId,
			request ?: CompleteAdverseActionRequest(),
		)
		return ApiResult.ok(message = "措施已完成")
	}
}
