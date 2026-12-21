package com.ljq.nursing.modules.sheetruntime.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.sheetruntime.api.dto.SheetHttpProxyRequest
import com.ljq.nursing.modules.sheetruntime.api.dto.SheetHttpProxyResponse
import com.ljq.nursing.modules.sheetruntime.api.dto.SheetSqlRequest
import com.ljq.nursing.modules.sheetruntime.api.dto.SheetSqlResponse
import com.ljq.nursing.modules.sheetruntime.application.SheetRuntimeService
import com.ljq.nursing.security.PermissionCodes
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * 文书引擎宿主运行时：SerSQL 与 utils.api 由护理后端承接。
 */
@RestController
@RequestMapping("/api/sheet-runtime")
@PreAuthorize(
	"@authz.any('${PermissionCodes.PLAT_ACCESS}', '${PermissionCodes.CLINICAL_RECORDS}', " +
		"'${PermissionCodes.CLINICAL_ASSESS}', '${PermissionCodes.CLINICAL_TASKS}')",
)
class SheetRuntimeController(
	private val runtime: SheetRuntimeService,
) {
	@PostMapping("/sql")
	fun sql(@RequestBody request: SheetSqlRequest): ApiResult<SheetSqlResponse> {
		return ApiResult.ok(runtime.execSql(request))
	}

	@PostMapping("/http")
	fun http(@RequestBody request: SheetHttpProxyRequest): ApiResult<SheetHttpProxyResponse> {
		return ApiResult.ok(runtime.proxyHttp(request))
	}
}
