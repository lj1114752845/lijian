package com.ljq.nursing.modules.bedside.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.api.dto.BedsideStepRequest
import com.ljq.nursing.modules.bedside.api.dto.BedsideStepResultVo
import com.ljq.nursing.modules.bedside.api.dto.BedsideVerifierCandidateVo
import com.ljq.nursing.modules.bedside.application.BedsideSecondCheckGuard
import com.ljq.nursing.modules.bedside.application.BedsideStepService
import com.ljq.nursing.modules.bedside.application.BedsideWorkScope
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

/** 床旁统一执行入口：所有作业类型按 action 完成。 */
@RestController
@RequestMapping("/api/bedside/works")
@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_BEDSIDE}')")
class BedsideStepController(
	private val stepService: BedsideStepService,
	private val secondCheck: BedsideSecondCheckGuard,
	private val scope: BedsideWorkScope,
) {
	@PostMapping("/{id}/steps/{action}")
	fun complete(
		@PathVariable id: String,
		@PathVariable action: String,
		@Valid @RequestBody(required = false) body: BedsideStepRequest?,
	): ApiResult<BedsideStepResultVo> =
		ApiResult.ok(
			stepService.complete(id, action, SecurityUsers.require(), body ?: BedsideStepRequest()),
			message = "已执行",
		)

	/** 双人核对复核人候选：本病区在职护士，排除本人。 */
	@GetMapping("/verifier-candidates")
	fun verifierCandidates(@RequestParam wardCode: String): ApiResult<List<BedsideVerifierCandidateVo>> {
		val user = SecurityUsers.require()
		val ward = wardCode.trim().takeIf { it.isNotEmpty() }
			?: throw BizException.badRequest("病区不能为空")
		scope.assertWardInScope(user, ward)
		return ApiResult.ok(secondCheck.candidates(user, ward))
	}
}
