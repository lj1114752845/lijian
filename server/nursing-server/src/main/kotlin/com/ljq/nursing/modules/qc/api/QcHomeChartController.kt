package com.ljq.nursing.modules.qc.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.qc.api.dto.QcHomeProcRequest
import com.ljq.nursing.modules.qc.application.QcHomeChartService
import com.ljq.nursing.security.PermissionCodes
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 质控看板：只执行存过返回行；数据解析（parse）在前端。 */
@RestController
@PreAuthorize("isAuthenticated()")
@RequestMapping("/api/qc/home")
class QcHomeChartController(
	private val chart: QcHomeChartService,
) {
	@PostMapping("/proc")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_ACCESS}')")
	fun proc(@RequestBody body: QcHomeProcRequest): ApiResult<List<Map<String, String>>> =
		ApiResult.ok(chart.call(procedure = body.procedure, args = body.args))
}
