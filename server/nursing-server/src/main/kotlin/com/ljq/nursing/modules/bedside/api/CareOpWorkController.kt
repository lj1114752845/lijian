package com.ljq.nursing.modules.bedside.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.api.dto.BedsideWorkVo
import com.ljq.nursing.modules.bedside.application.CareOpWorkService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** 护理治疗两类作业查询。执行统一走 /api/bedside/works/{id}/steps/{action}。 */
@RestController
@RequestMapping("/api/care-op/works")
@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_BEDSIDE}')")
class CareOpWorkController(
	private val careOpWorkService: CareOpWorkService,
) {
	@GetMapping
	fun list(
		@RequestParam(required = false) wardCode: String?,
		@RequestParam(required = false) cureNo: String?,
		@RequestParam(required = false) status: String?,
		/** true=仅我的管辖（责护=本人；无责护兜底可见） */
		@RequestParam(required = false, defaultValue = "false") myPatients: Boolean,
	): ApiResult<List<BedsideWorkVo>> {
		val user = SecurityUsers.require()
		val cure = cureNo?.trim()?.takeIf { it.isNotEmpty() }
		val ward = wardCode?.trim()?.takeIf { it.isNotEmpty() }
		val list = when {
			cure != null -> careOpWorkService.listByCure(user, cure, status)
			ward != null -> careOpWorkService.listByWard(user, ward, status, myPatients)
			else -> throw BizException.badRequest("诊疗号或病区不能为空")
		}
		return ApiResult.ok(list)
	}
}
