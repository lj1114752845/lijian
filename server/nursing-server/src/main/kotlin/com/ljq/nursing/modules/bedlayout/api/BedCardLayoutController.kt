package com.ljq.nursing.modules.bedlayout.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.bedlayout.api.dto.BedCardLayoutVo
import com.ljq.nursing.modules.bedlayout.api.dto.SaveBedCardLayoutRequest
import com.ljq.nursing.modules.bedlayout.api.dto.SetDefaultLayoutRequest
import com.ljq.nursing.modules.bedlayout.application.BedCardLayoutService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@PreAuthorize("isAuthenticated()")
@RequestMapping("/api/bed-card-layouts")
class BedCardLayoutController(
	private val bedCardLayoutService: BedCardLayoutService,
) {
	/**
	 * 查布局。
	 * - exact=false、无 code：有效默认（WARD→GLOBAL）
	 * - exact=true、无 code：当前 scope 默认，不回退
	 * - 有 code：按 code 精确（exact 控制是否允许仅当前 scope）
	 */
	/** 只读有效布局；前端优先走 `/api/lookups/ui-layouts`。本接口保留供平台/旧客户端。 */
	@GetMapping
	fun get(
		@RequestParam(required = false) wardCode: String?,
		@RequestParam(required = false, defaultValue = "false") exact: Boolean,
		@RequestParam(required = false, defaultValue = "BED_CARD") layoutType: String,
		@RequestParam(required = false) code: String?,
	): ApiResult<BedCardLayoutVo?> {
		val c = code?.trim().orEmpty()
		val vo = when {
			c.isNotEmpty() && exact -> {
				val scope = if (wardCode.isNullOrBlank()) "GLOBAL" else "WARD"
				bedCardLayoutService.getByCode(layoutType, scope, wardCode, c)
			}
			c.isNotEmpty() -> {
				val ward = wardCode?.trim().orEmpty()
				if (ward.isNotEmpty()) {
					bedCardLayoutService.getByCode(layoutType, "WARD", ward, c)
						?: bedCardLayoutService.getByCode(layoutType, "GLOBAL", null, c)
				} else {
					bedCardLayoutService.getByCode(layoutType, "GLOBAL", null, c)
				}
			}
			exact -> bedCardLayoutService.getExact(wardCode, layoutType)
			else -> bedCardLayoutService.getEffective(wardCode, layoutType)
		}
		return ApiResult.ok(vo)
	}

	@GetMapping("/list")
	@PreAuthorize(
		"@authz.any('${PermissionCodes.PLAT_ACCESS}', '${PermissionCodes.BEDS_VIEW}', " +
			"'${PermissionCodes.DASH_VIEW}', '${PermissionCodes.QC_ACCESS}')",
	)
	fun list(
		@RequestParam(required = false, defaultValue = "BED_CARD") layoutType: String,
	): ApiResult<List<BedCardLayoutVo>> {
		return ApiResult.ok(bedCardLayoutService.list(layoutType))
	}

	@PutMapping
	@PreAuthorize(
		"@authz.any('${PermissionCodes.PLAT_ACCESS}', '${PermissionCodes.QC_HOME_EDIT}')",
	)
	fun save(@RequestBody body: SaveBedCardLayoutRequest): ApiResult<BedCardLayoutVo> {
		return ApiResult.ok(bedCardLayoutService.save(SecurityUsers.require(), body), message = "已保存")
	}

	@PostMapping("/default")
	@PreAuthorize(
		"@authz.any('${PermissionCodes.PLAT_ACCESS}', '${PermissionCodes.QC_HOME_EDIT}')",
	)
	fun setDefault(@RequestBody body: SetDefaultLayoutRequest): ApiResult<BedCardLayoutVo> {
		return ApiResult.ok(bedCardLayoutService.setDefault(SecurityUsers.require(), body), message = "已设为默认")
	}

	@DeleteMapping
	@PreAuthorize(
		"@authz.any('${PermissionCodes.PLAT_ACCESS}', '${PermissionCodes.QC_HOME_EDIT}')",
	)
	fun delete(
		@RequestParam layoutType: String,
		@RequestParam scope: String,
		@RequestParam(required = false) wardCode: String?,
		@RequestParam(required = false) code: String?,
	): ApiResult<Unit> {
		bedCardLayoutService.delete(SecurityUsers.require(), layoutType, scope, wardCode, code)
		return ApiResult.ok(message = "已删除")
	}
}
