package com.ljq.nursing.modules.care.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.care.api.dto.ApplyCareMeasuresRequest
import com.ljq.nursing.modules.care.api.dto.ApplyCareMeasuresVo
import com.ljq.nursing.modules.care.application.CareMeasureService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 临床勾选护理措施（评估归档弹窗 / 任务入口确认）。 */
@RestController
@RequestMapping("/api/care-measures")
@PreAuthorize(
	"@authz.any('${PermissionCodes.CLINICAL_ASSESS}', '${PermissionCodes.CLINICAL_TASKS}')",
)
class CareMeasureController(
	private val service: CareMeasureService,
) {
	@PostMapping("/apply")
	fun apply(@RequestBody body: ApplyCareMeasuresRequest): ApiResult<ApplyCareMeasuresVo> =
		ApiResult.ok(service.applySelected(body, SecurityUsers.require()), message = "已应用措施")
}
