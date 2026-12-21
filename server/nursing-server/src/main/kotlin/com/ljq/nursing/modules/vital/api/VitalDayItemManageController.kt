package com.ljq.nursing.modules.vital.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.vital.api.dto.SaveVitalDayItemsRequest
import com.ljq.nursing.modules.vital.api.dto.VitalDayItemVo
import com.ljq.nursing.modules.vital.application.VitalDayItemService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 体温单日项目配置（布局维护）。 */
@RestController
@RequestMapping("/api/vital-day-items")
@PreAuthorize("@authz.allow('${PermissionCodes.PLAT_ACCESS}')")
class VitalDayItemManageController(
	private val dayItems: VitalDayItemService,
) {
	@GetMapping
	fun listAll(): ApiResult<List<VitalDayItemVo>> = ApiResult.ok(dayItems.listAll())

	@PutMapping
	fun replaceAll(@RequestBody body: SaveVitalDayItemsRequest): ApiResult<List<VitalDayItemVo>> {
		return ApiResult.ok(
			dayItems.replaceAll(SecurityUsers.require(), body.items),
			message = "已保存日项目配置",
		)
	}
}
