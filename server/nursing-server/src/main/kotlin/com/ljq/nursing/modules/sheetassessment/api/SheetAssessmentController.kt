package com.ljq.nursing.modules.sheetassessment.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.sheetassessment.api.dto.SaveSheetAssessmentDraftRequest
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentIdVo
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentSummaryVo
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentVo
import com.ljq.nursing.modules.sheetassessment.api.dto.SubmitSheetAssessmentRequest
import com.ljq.nursing.modules.sheetassessment.application.SheetAssessmentService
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
import java.time.Instant

/**
 * 文书填写（评估 / 护理记录 / 任务入口）：列表、打开、暂存、归档。
 * 模板配置走 /api/lookups/sheets（登录即可）。
 * 本接口按 `record_visible` 鉴权：记录可见→clinical:records；记录不可见→clinical:assess 或 clinical:tasks；
 * 床旁/输血流程挂载文书认 clinical:bedside。`assess_hidden` 只控制评估目录/历史展示。
 * 列表 scope=RECORD 查护理记录历史，scope=ASSESS 查评估历史（排除评估隐藏）。
 */
@RestController
@RequestMapping("/api/sheet-assessments")
@PreAuthorize(
	"@authz.any('${PermissionCodes.CLINICAL_ASSESS}', '${PermissionCodes.CLINICAL_RECORDS}', '${PermissionCodes.CLINICAL_TASKS}', '${PermissionCodes.CLINICAL_BEDSIDE}')",
)
class SheetAssessmentController(
	private val sheetAssessmentService: SheetAssessmentService,
) {
	@GetMapping
	fun list(
		@RequestParam cureNo: String,
		@RequestParam(required = false) sheetCode: String?,
		@RequestParam(required = false) status: Int?,
		@RequestParam(required = false) from: Instant?,
		@RequestParam(required = false) to: Instant?,
		@RequestParam(required = false, defaultValue = "false") includeDetails: Boolean,
		@RequestParam(required = false) scope: String?,
	): ApiResult<List<SheetAssessmentSummaryVo>> {
		return ApiResult.ok(
			sheetAssessmentService.list(
				SecurityUsers.require(),
				cureNo,
				sheetCode,
				status,
				from,
				to,
				includeDetails,
				scope,
			),
		)
	}

	@GetMapping("/{id}")
	fun open(@PathVariable id: String): ApiResult<SheetAssessmentVo> {
		return ApiResult.ok(sheetAssessmentService.open(SecurityUsers.require(), id))
	}

	@PutMapping("/draft")
	fun saveDraft(@Valid @RequestBody request: SaveSheetAssessmentDraftRequest): ApiResult<SheetAssessmentIdVo> {
		return ApiResult.ok(sheetAssessmentService.saveDraft(request, SecurityUsers.require()), message = "已暂存")
	}

	@PostMapping("/submit")
	fun submit(@Valid @RequestBody request: SubmitSheetAssessmentRequest): ApiResult<SheetAssessmentIdVo> {
		return ApiResult.ok(sheetAssessmentService.submit(request, SecurityUsers.require()), message = "已保存")
	}

	/** 删除草稿（仅草稿可删；归档 409）。 */
	@DeleteMapping("/{id}")
	fun deleteDraft(@PathVariable id: String): ApiResult<Unit> {
		sheetAssessmentService.deleteDraft(SecurityUsers.require(), id)
		return ApiResult.ok(Unit, message = "已删除")
	}
}
