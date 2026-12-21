package com.ljq.nursing.modules.auth.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.common.api.PageQuery
import com.ljq.nursing.common.api.PageResult
import com.ljq.nursing.modules.auth.api.dto.LoginLogRowVo
import com.ljq.nursing.modules.auth.application.LoginLogService
import com.ljq.nursing.security.PermissionCodes
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.Instant

/**
 * 系统平台：登录成功审计只读列表。
 * GET /api/login-logs?empNo=&userName=&clientChannel=&deviceType=&from=&to=&page=&pageSize=
 */
@RestController
@RequestMapping("/api/login-logs")
@PreAuthorize("@authz.allow('${PermissionCodes.PLAT_ACCESS}')")
class LoginLogController(
	private val loginLogService: LoginLogService,
) {
	@GetMapping
	fun list(
		@RequestParam(required = false) empNo: String?,
		@RequestParam(required = false) userName: String?,
		@RequestParam(required = false) clientChannel: String?,
		@RequestParam(required = false) deviceType: String?,
		@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) from: Instant?,
		@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) to: Instant?,
		@RequestParam(required = false) page: Int?,
		@RequestParam(required = false) pageSize: Int?,
	): ApiResult<PageResult<LoginLogRowVo>> {
		return ApiResult.ok(
			loginLogService.page(
				empNo = empNo,
				userName = userName,
				clientChannel = clientChannel,
				deviceType = deviceType,
				from = from,
				to = to,
				pageQuery = PageQuery.of(page, pageSize),
			),
		)
	}
}
