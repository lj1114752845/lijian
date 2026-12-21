package com.ljq.nursing.modules.qc.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.qc.api.dto.CompleteQcCheckIssueRequest
import com.ljq.nursing.modules.qc.api.dto.CompleteQcCheckItemRequest
import com.ljq.nursing.modules.qc.api.dto.QcCheckIssueDetailVo
import com.ljq.nursing.modules.qc.api.dto.QcCheckIssueTodoVo
import com.ljq.nursing.modules.qc.api.dto.QcCheckItemTodoVo
import com.ljq.nursing.modules.qc.application.QcCheckService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import jakarta.validation.Valid
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * 检查问题整改 / 自查条目：护理「我的」与质控工作台同源。
 */
@RestController
@PreAuthorize("isAuthenticated()")
@RequestMapping("/api/qc")
class QcCheckIssueController(
	private val service: QcCheckService,
) {
	@GetMapping("/check-issues/mine")
	@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_QC_CHECK}')")
	fun mine(@RequestParam(required = false) status: String?): ApiResult<List<QcCheckIssueTodoVo>> {
		return ApiResult.ok(service.listMyIssues(SecurityUsers.require(), status))
	}

	/** 计划执行人：执行中自查项交证待办。 */
	@GetMapping("/check-scores/mine")
	@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_QC_CHECK}')")
	fun mineSelfItems(): ApiResult<List<QcCheckItemTodoVo>> {
		return ApiResult.ok(service.listMySelfItems(SecurityUsers.require()))
	}

	/** 责任人只读详情：问题 + 整改证据 + 同次检查打分。 */
	@GetMapping("/check-issues/mine/{issueId}")
	@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_QC_CHECK}')")
	fun mineDetail(@PathVariable issueId: Long): ApiResult<QcCheckIssueDetailVo> {
		return ApiResult.ok(service.getMyIssue(SecurityUsers.require(), issueId))
	}

	@GetMapping("/check-issues/pending")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun pending(): ApiResult<List<QcCheckIssueTodoVo>> {
		return ApiResult.ok(service.listPendingOpenIssues(SecurityUsers.require()))
	}

	@PostMapping("/check-issues/{issueId}/complete")
	@PreAuthorize(
		"@authz.any('${PermissionCodes.CLINICAL_QC_CHECK}', '${PermissionCodes.QC_CHECK_VIEW}')",
	)
	fun completeMine(
		@PathVariable issueId: Long,
		@Valid @RequestBody(required = false) request: CompleteQcCheckIssueRequest?,
	): ApiResult<Unit> {
		service.completeMyIssue(
			SecurityUsers.require(),
			issueId,
			request ?: CompleteQcCheckIssueRequest(),
		)
		return ApiResult.ok(message = "整改已完成")
	}

	@PostMapping("/check-scores/{scoreId}/complete")
	@PreAuthorize(
		"@authz.any('${PermissionCodes.CLINICAL_QC_CHECK}', '${PermissionCodes.QC_CHECK_VIEW}')",
	)
	fun completeMyScore(
		@PathVariable scoreId: Long,
		@Valid @RequestBody(required = false) request: CompleteQcCheckItemRequest?,
	): ApiResult<Unit> {
		service.completeMyItem(
			SecurityUsers.require(),
			scoreId,
			request ?: CompleteQcCheckItemRequest(),
		)
		return ApiResult.ok(message = "自查证据已提交")
	}
}
