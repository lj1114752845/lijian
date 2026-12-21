package com.ljq.nursing.modules.vital.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.vital.api.dto.SaveVitalSignItemsRequest
import com.ljq.nursing.modules.vital.api.dto.VitalSignItemVo
import com.ljq.nursing.modules.vital.application.VitalSignItemService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 体温单时点体征配置（布局维护）。 */
@RestController
@RequestMapping("/api/vital-sign-items")
@PreAuthorize("@authz.allow('${PermissionCodes.PLAT_ACCESS}')")
class VitalSignItemManageController(
	private val signItems: VitalSignItemService,
) {
	@GetMapping
	fun listAll(): ApiResult<List<VitalSignItemVo>> = ApiResult.ok(signItems.listAll())

	@PutMapping
	fun replaceAll(@RequestBody body: SaveVitalSignItemsRequest): ApiResult<List<VitalSignItemVo>> {
		return ApiResult.ok(
			signItems.replaceAll(SecurityUsers.require(), body.items),
			message = "已保存体征配置",
		)
	}
}
