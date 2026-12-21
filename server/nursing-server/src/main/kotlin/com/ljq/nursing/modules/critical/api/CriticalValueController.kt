package com.ljq.nursing.modules.critical.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.critical.api.dto.CriticalValueSignVo
import com.ljq.nursing.modules.critical.api.dto.CriticalValueVo
import com.ljq.nursing.modules.critical.application.CriticalValueService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/critical-values")
@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_TASKS}')")
class CriticalValueController(
	private val criticalValueService: CriticalValueService,
) {
	/**
	 * 强制弹窗：当前护士在本病区应签收的开放危急值（责护=本人；无责护兜底全员）。
	 * 跨端消失由 TASK_CHANGED SSE 驱动。
	 */
	@GetMapping("/alerts")
	fun alerts(@RequestParam wardCode: String): ApiResult<List<CriticalValueVo>> =
		ApiResult.ok(criticalValueService.alerts(SecurityUsers.require(), wardCode))

	/** 签收：仅开放态；已被他端签收或 HIS 作废返回 409。 */
	@PostMapping("/{id}/sign")
	fun sign(@PathVariable id: String): ApiResult<CriticalValueSignVo> =
		ApiResult.ok(criticalValueService.sign(SecurityUsers.require(), id), message = "已签收")
}
