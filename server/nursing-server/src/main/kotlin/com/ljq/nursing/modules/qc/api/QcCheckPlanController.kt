package com.ljq.nursing.modules.qc.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.qc.api.dto.AssignQcCheckIssueRequest
import com.ljq.nursing.modules.qc.api.dto.CompleteQcCheckIssueRequest
import com.ljq.nursing.modules.qc.api.dto.CompleteQcCheckItemRequest
import com.ljq.nursing.modules.qc.api.dto.CreateQcCheckPlanRequest
import com.ljq.nursing.modules.qc.api.dto.CreateQcCheckPlanResult
import com.ljq.nursing.modules.qc.api.dto.FollowupQcCheckIssueRequest
import com.ljq.nursing.modules.qc.api.dto.QcCheckPlanVo
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckIssueRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckPlanRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckRecordRequest
import com.ljq.nursing.modules.qc.api.dto.StartQcCheckBatchRequest
import com.ljq.nursing.modules.qc.api.dto.StartQcCheckPlanRequest
import com.ljq.nursing.modules.qc.api.dto.StartQcCheckResult
import com.ljq.nursing.modules.qc.application.QcCheckService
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

/**
 * 质控检查计划与执行。
 * 只读 list/get：护理台账 [PermissionCodes.CLINICAL_QC_CHECK] 或质控 [PermissionCodes.QC_CHECK_VIEW]；
 * 写操作仅质控 [PermissionCodes.QC_CHECK_VIEW]。
 */
@RestController
@PreAuthorize("isAuthenticated()")
@RequestMapping("/api/qc/check-plans")
class QcCheckPlanController(
	private val service: QcCheckService,
) {
	@GetMapping
	@PreAuthorize(
		"@authz.any('${PermissionCodes.CLINICAL_QC_CHECK}', '${PermissionCodes.QC_CHECK_VIEW}')",
	)
	fun list(@RequestParam(required = false) status: String?): ApiResult<List<QcCheckPlanVo>> {
		return ApiResult.ok(service.listPlans(SecurityUsers.require(), status))
	}

	@GetMapping("/{id}")
	@PreAuthorize(
		"@authz.any('${PermissionCodes.CLINICAL_QC_CHECK}', '${PermissionCodes.QC_CHECK_VIEW}')",
	)
	fun get(@PathVariable id: Long): ApiResult<QcCheckPlanVo> {
		return ApiResult.ok(service.getPlan(SecurityUsers.require(), id))
	}

	@PostMapping
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun create(@Valid @RequestBody request: CreateQcCheckPlanRequest): ApiResult<CreateQcCheckPlanResult> {
		val result = service.createPlan(SecurityUsers.require(), request)
		val msg = if (result.planIds.size > 1) {
			"已下发 ${result.planIds.size} 个病区计划"
		} else {
			"计划已创建"
		}
		return ApiResult.ok(result, message = msg)
	}

	@PutMapping("/{id}")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun update(
		@PathVariable id: Long,
		@Valid @RequestBody request: SaveQcCheckPlanRequest,
	): ApiResult<Unit> {
		service.updatePlan(SecurityUsers.require(), id, request)
		return ApiResult.ok(message = "计划已保存")
	}

	/**
	 * 检查组一并开始待执行病区计划。
	 * 路径用 /batches/start，避免与 GET /{id} 把 batch-start 当成 id。
	 */
	@PostMapping("/batches/start")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun startBatch(@Valid @RequestBody request: StartQcCheckBatchRequest): ApiResult<StartQcCheckResult> {
		val result = service.startBatch(
			SecurityUsers.require(),
			request.batchNo,
			request.notifyAssignee,
		)
		val n = result.startedPlanIds.size
		return ApiResult.ok(
			result,
			message = if (request.notifyAssignee) "已开始 $n 个病区并通知执行人" else "已开始 $n 个病区检查",
		)
	}

	@PostMapping("/{id}/start")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun start(
		@PathVariable id: Long,
		@RequestBody(required = false) request: StartQcCheckPlanRequest?,
	): ApiResult<StartQcCheckResult> {
		val notify = request?.notifyAssignee == true
		val result = service.startPlan(SecurityUsers.require(), id, notify)
		return ApiResult.ok(
			result,
			message = if (notify) "已开始检查并通知执行人" else "已开始检查",
		)
	}

	@PostMapping("/{id}/cancel")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun cancel(@PathVariable id: Long): ApiResult<Unit> {
		service.cancelPlan(SecurityUsers.require(), id)
		return ApiResult.ok(message = "计划已取消")
	}

	@PutMapping("/{id}/record")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun saveRecord(
		@PathVariable id: Long,
		@Valid @RequestBody request: SaveQcCheckRecordRequest,
	): ApiResult<Unit> {
		service.saveRecord(SecurityUsers.require(), id, request)
		return ApiResult.ok(message = "检查结果已保存")
	}

	/** 质控端交/改单条证据（不整单保存，避免草稿打分未齐时 400）。 */
	@PostMapping("/{id}/scores/{scoreId}/evidence")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun saveScoreEvidence(
		@PathVariable id: Long,
		@PathVariable scoreId: Long,
		@Valid @RequestBody request: CompleteQcCheckItemRequest,
	): ApiResult<Unit> {
		service.saveScoreEvidence(SecurityUsers.require(), id, scoreId, request)
		return ApiResult.ok(message = "证据已保存")
	}

	@PostMapping("/{id}/submit")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun submit(
		@PathVariable id: Long,
		@Valid @RequestBody request: SaveQcCheckRecordRequest,
	): ApiResult<Unit> {
		service.submitRecord(SecurityUsers.require(), id, request)
		return ApiResult.ok(message = "检查已提交完成")
	}

	@PostMapping("/{id}/close")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun close(@PathVariable id: Long): ApiResult<Unit> {
		service.closePlan(SecurityUsers.require(), id)
		return ApiResult.ok(message = "检查已完成")
	}

	@PostMapping("/{id}/issues")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun createIssue(
		@PathVariable id: Long,
		@Valid @RequestBody request: SaveQcCheckIssueRequest,
	): ApiResult<Map<String, Long>> {
		val issueId = service.createIssue(SecurityUsers.require(), id, request)
		return ApiResult.ok(mapOf("id" to issueId), message = "已添加整改问题")
	}

	@DeleteMapping("/{id}/issues/{issueId}")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun deleteIssue(
		@PathVariable id: Long,
		@PathVariable issueId: Long,
	): ApiResult<Unit> {
		service.deleteIssue(SecurityUsers.require(), id, issueId)
		return ApiResult.ok(message = "已删除问题")
	}

	@PutMapping("/{id}/issues/{issueId}/assign")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun assignIssue(
		@PathVariable id: Long,
		@PathVariable issueId: Long,
		@Valid @RequestBody request: AssignQcCheckIssueRequest,
	): ApiResult<Unit> {
		service.assignIssue(SecurityUsers.require(), id, issueId, request)
		return ApiResult.ok(message = "已指派整改责任人")
	}

	@PostMapping("/{id}/issues/{issueId}/complete")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun completeIssue(
		@PathVariable id: Long,
		@PathVariable issueId: Long,
		@RequestBody(required = false) request: CompleteQcCheckIssueRequest?,
	): ApiResult<Unit> {
		service.completeIssue(
			SecurityUsers.require(),
			id,
			issueId,
			request ?: CompleteQcCheckIssueRequest(),
		)
		return ApiResult.ok(message = "问题整改已完成")
	}

	@PostMapping("/{id}/issues/{issueId}/followup")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_CHECK_VIEW}')")
	fun followupIssue(
		@PathVariable id: Long,
		@PathVariable issueId: Long,
		@Valid @RequestBody request: FollowupQcCheckIssueRequest,
	): ApiResult<Unit> {
		service.followupIssue(SecurityUsers.require(), id, issueId, request)
		val msg = if (request.result.equals("INEFFECTIVE", ignoreCase = true)) {
			"已打回，责任人需重新完成"
		} else {
			"已标为有效"
		}
		return ApiResult.ok(message = msg)
	}
}
