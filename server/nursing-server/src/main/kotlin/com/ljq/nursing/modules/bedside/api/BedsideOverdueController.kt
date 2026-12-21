package com.ljq.nursing.modules.bedside.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.bedside.api.dto.BedsideOverdueVo
import com.ljq.nursing.modules.bedside.application.BedsideOverdueService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** 床旁逾期清单：逾期是读路径按 due_time 计算的展示态，不改作业状态。 */
@RestController
@RequestMapping("/api/bedside/works")
@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_BEDSIDE}')")
class BedsideOverdueController(
	private val overdue: BedsideOverdueService,
) {
	@GetMapping("/overdue")
	fun list(@RequestParam(required = false) wardCode: String?): ApiResult<List<BedsideOverdueVo>> =
		ApiResult.ok(overdue.list(SecurityUsers.require(), wardCode.orEmpty()))
}
