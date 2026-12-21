package com.ljq.nursing.modules.transfusion.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.transfusion.api.dto.BloodBedsideCheckRequest
import com.ljq.nursing.modules.transfusion.api.dto.BloodCheckCompleteRequest
import com.ljq.nursing.modules.transfusion.api.dto.BloodCheckVo
import com.ljq.nursing.modules.transfusion.application.TransfusionCheckService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/blood/checks")
@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_BEDSIDE}')")
class BloodCheckController(
	private val service: TransfusionCheckService,
) {
	@GetMapping
	fun list(
		@RequestParam(required = false) wardCode: String?,
		@RequestParam(required = false) cureNo: String?,
		/** 结论码：-1 待核对 / 1 已核对 / 5 未通过 / 2 已取消，不传返回全部。 */
		@RequestParam(required = false) status: Int?,
		@RequestParam(required = false) checkType: String?,
	): ApiResult<List<BloodCheckVo>> {
		val user = SecurityUsers.require()
		val cure = cureNo?.trim()?.takeIf { it.isNotEmpty() }
		val ward = wardCode?.trim()?.takeIf { it.isNotEmpty() }
		val list = when {
			cure != null -> service.listByCure(user, cure, status, checkType)
			ward != null -> service.listByWard(user, ward, status, checkType)
			else -> throw BizException.badRequest("诊疗号或病区不能为空")
		}
		return ApiResult.ok(list)
	}

	@PostMapping("/{id}/complete")
	fun complete(
		@PathVariable id: String,
		@RequestBody(required = false) body: BloodCheckCompleteRequest?,
	): ApiResult<BloodCheckVo> =
		ApiResult.ok(
			service.complete(id, SecurityUsers.require(), body ?: BloodCheckCompleteRequest()),
			message = "已完成核对",
		)

	@PostMapping("/bags/{bagId}/bedside")
	fun bedside(
		@PathVariable bagId: String,
		@RequestBody(required = false) body: BloodBedsideCheckRequest?,
	): ApiResult<BloodCheckVo> =
		ApiResult.ok(
			service.createBedside(bagId, SecurityUsers.require(), body?.let {
				BloodCheckCompleteRequest(it.proofs, it.remark)
			} ?: BloodCheckCompleteRequest()),
			message = "已完成床旁双人核对",
		)
}
