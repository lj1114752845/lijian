package com.ljq.nursing.modules.bed.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.bed.api.dto.BedPatientVo
import com.ljq.nursing.modules.bed.api.dto.BedWardVo
import com.ljq.nursing.modules.bed.application.BedService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** 床位卡 / 病人操作：按登录人数据范围返回病区页签与占床病人。 */
@RestController
@RequestMapping("/api")
@PreAuthorize("@authz.allow('${PermissionCodes.BEDS_VIEW}') or @authz.anyClinicalModule()")
class BedController(
	private val bedService: BedService,
) {
	@GetMapping("/beds/wards")
	fun listWards(): ApiResult<List<BedWardVo>> {
		return ApiResult.ok(bedService.listWards(SecurityUsers.require()))
	}

	/**
	 * @param cureNo 诊疗号，精确返回该条（未命中返回空数组）
	 * @param mode `in`（默认在床）/ `recent_out`（近期出院）
	 * @param outFrom / outTo `yyyy-MM-dd`，仅 recent_out；缺省近 14 天
	 */
	@GetMapping("/beds")
	fun listPatients(
		@RequestParam(name = "wardCode", required = false) wardCode: String?,
		@RequestParam(name = "cureNo", required = false) cureNo: String?,
		@RequestParam(name = "mode", required = false) mode: String?,
		@RequestParam(name = "outFrom", required = false) outFrom: String?,
		@RequestParam(name = "outTo", required = false) outTo: String?,
	): ApiResult<List<BedPatientVo>> {
		return ApiResult.ok(
			bedService.listPatients(SecurityUsers.require(), wardCode, cureNo, mode, outFrom, outTo),
		)
	}
}
