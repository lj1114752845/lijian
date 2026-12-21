package com.ljq.nursing.modules.nursetask.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.common.api.TimelineVo
import com.ljq.nursing.modules.nursetask.api.dto.BatchCompleteRequest
import com.ljq.nursing.modules.nursetask.api.dto.BatchCompleteResultVo
import com.ljq.nursing.modules.nursetask.api.dto.CompleteTaskRequest
import com.ljq.nursing.modules.nursetask.api.dto.NurseTaskIdVo
import com.ljq.nursing.modules.nursetask.api.dto.NurseTaskVo
import com.ljq.nursing.modules.nursetask.application.NurseTaskService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/nurse-tasks")
@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_TASKS}')")
class NurseTaskController(
	private val nurseTaskService: NurseTaskService,
) {
	/**
	 * 任务列表：`cureNo` 按病人；`wardCode` 按病区（可再加 `cureNo` 筛病人）。
	 * `myPatients=true`：病区列表仅责护病人（及指派给本人的任务）。至少传 cureNo/wardCode 其一。
	 */
	@GetMapping
	fun list(
		@RequestParam(required = false) cureNo: String?,
		@RequestParam(required = false) wardCode: String?,
		@RequestParam(required = false) status: Int?,
		@RequestParam(required = false) sourceType: String?,
		@RequestParam(required = false) taskType: String?,
		@RequestParam(required = false, defaultValue = "false") myPatients: Boolean,
	): ApiResult<List<NurseTaskVo>> {
		return ApiResult.ok(
			nurseTaskService.list(
				SecurityUsers.require(),
				cureNo,
				wardCode,
				status,
				sourceType,
				taskType,
				myPatients,
			),
		)
	}

	/**
	 * 时间轴（只读）：行=病人、列=实际有任务的整点小时（空小时不展示），不限制未来时间。
	 * `cureNos` 不传即整个病区，传入则只看指定病人（可多选）。
	 * `planTime` 为空的未完成任务原样返回，前端标「未排期」。
	 */
	@GetMapping("/timeline")
	fun timeline(
		@RequestParam wardCode: String,
		@RequestParam(required = false) cureNos: List<String> = emptyList(),
		@RequestParam(required = false, defaultValue = "false") myPatients: Boolean,
	): ApiResult<TimelineVo> =
		ApiResult.ok(nurseTaskService.timeline(SecurityUsers.require(), wardCode, cureNos, myPatients))

	@PostMapping("/{id}/complete")
	fun complete(
		@PathVariable id: String,
		@RequestBody(required = false) body: CompleteTaskRequest?,
	): ApiResult<NurseTaskIdVo> {
		val vo = nurseTaskService.complete(
			id,
			SecurityUsers.require(),
			body?.proofs.orEmpty(),
			body?.evidenceKey,
			body?.evidenceData,
			body?.pharmBarcodeAck,
		)
		return ApiResult.ok(
			vo,
			message = if (vo.completed) "已完成" else "证据已保存，请继续提交其余证据",
		)
	}

	/** 批量完成：items[].proofs 须覆盖该任务完整 beforeComplete（含 patient + task scope）。 */
	@PostMapping("/batch-complete")
	fun batchComplete(@RequestBody body: BatchCompleteRequest): ApiResult<BatchCompleteResultVo> {
		return ApiResult.ok(
			nurseTaskService.batchComplete(SecurityUsers.require(), body.items.orEmpty()),
			message = "批量完成已处理",
		)
	}
}
