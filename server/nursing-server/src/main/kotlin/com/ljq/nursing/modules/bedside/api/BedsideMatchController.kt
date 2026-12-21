package com.ljq.nursing.modules.bedside.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.bedside.api.dto.BedsideMatchVo
import com.ljq.nursing.modules.bedside.api.dto.BedsideWorkDetailVo
import com.ljq.nursing.modules.bedside.application.BedsideMatchService
import com.ljq.nursing.modules.bedside.application.BedsideWorkQueryService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/bedside/works")
@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_BEDSIDE}')")
class BedsideMatchController(
	private val matchService: BedsideMatchService,
	private val workQuery: BedsideWorkQueryService,
) {
	/**
	 * 病人上下文下扫物品码：唯一命中一条开放作业；
	 * 命中多条且无法自动收敛时 `id` 为空、`candidates` 列出候选，由前台选择后再按 id 取详情。
	 */
	@GetMapping("/match")
	fun match(
		@RequestParam cureNo: String,
		@RequestParam barcode: String,
		@RequestParam(required = false) kinds: String?,
	): ApiResult<BedsideMatchVo> {
		val kindList = kinds?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
		return ApiResult.ok(
			matchService.matchByBarcode(SecurityUsers.require(), cureNo, barcode, kindList),
		)
	}

	@GetMapping("/{id}")
	fun get(@PathVariable id: String): ApiResult<BedsideWorkDetailVo> =
		ApiResult.ok(workQuery.get(SecurityUsers.require(), id))
}
