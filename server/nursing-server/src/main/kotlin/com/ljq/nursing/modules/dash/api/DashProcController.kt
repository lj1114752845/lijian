package com.ljq.nursing.modules.dash.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.dash.api.dto.DashProcCallRequest
import com.ljq.nursing.modules.dash.application.DashProcService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 护理大屏：执行面板配置的存储过程（入参为前端已解析的字面量）。 */
@RestController
@RequestMapping("/api/dash")
@PreAuthorize("@authz.allow('${PermissionCodes.DASH_VIEW}')")
class DashProcController(
	private val dashProcService: DashProcService,
) {
	@PostMapping("/procedures/call")
	fun call(@RequestBody body: DashProcCallRequest): ApiResult<List<Map<String, String>>> {
		val rows = dashProcService.call(
			user = SecurityUsers.require(),
			procedure = body.procedure,
			args = body.args,
		)
		return ApiResult.ok(rows)
	}
}
