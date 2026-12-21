package com.ljq.nursing.modules.labexam.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.labexam.api.dto.LabExamBundleVo
import com.ljq.nursing.modules.labexam.application.LabExamService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/lab-exam")
@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_REPORTS}')")
class LabExamController(
	private val labExamService: LabExamService,
) {
	@GetMapping
	fun bundle(@RequestParam cureNo: String): ApiResult<LabExamBundleVo> {
		return ApiResult.ok(labExamService.bundle(SecurityUsers.require(), cureNo))
	}
}
