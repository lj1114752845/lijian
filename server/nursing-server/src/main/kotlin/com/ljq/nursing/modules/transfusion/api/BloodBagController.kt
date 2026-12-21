package com.ljq.nursing.modules.transfusion.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.transfusion.api.dto.BloodEventVo
import com.ljq.nursing.modules.transfusion.api.dto.BloodExecRequest
import com.ljq.nursing.modules.transfusion.api.dto.BloodExecResultVo
import com.ljq.nursing.modules.transfusion.application.TransfusionExecService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import jakarta.validation.Valid
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/blood/bags")
@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_BEDSIDE}')")
class BloodBagController(
	private val service: TransfusionExecService,
) {
	@PostMapping("/{id}/start")
	fun start(
		@PathVariable id: String,
		@Valid @RequestBody(required = false) body: BloodExecRequest?,
	): ApiResult<BloodExecResultVo> =
		ApiResult.ok(service.start(id, SecurityUsers.require(), body ?: BloodExecRequest()), message = "已开始输注")

	@PostMapping("/{id}/observe")
	fun observe(
		@PathVariable id: String,
		@Valid @RequestBody(required = false) body: BloodExecRequest?,
	): ApiResult<BloodExecResultVo> =
		ApiResult.ok(service.observe(id, SecurityUsers.require(), body ?: BloodExecRequest()), message = "已记录开始后观察")

	@PostMapping("/{id}/end")
	fun end(
		@PathVariable id: String,
		@Valid @RequestBody(required = false) body: BloodExecRequest?,
	): ApiResult<BloodExecResultVo> =
		ApiResult.ok(service.end(id, SecurityUsers.require(), body ?: BloodExecRequest()), message = "已结束输血")

	@PostMapping("/{id}/post-observe")
	fun postObserve(
		@PathVariable id: String,
		@Valid @RequestBody(required = false) body: BloodExecRequest?,
	): ApiResult<BloodExecResultVo> =
		ApiResult.ok(service.postObserve(id, SecurityUsers.require(), body ?: BloodExecRequest()), message = "已记录结束后观察")

	@PostMapping("/{id}/recycle")
	fun recycle(
		@PathVariable id: String,
		@Valid @RequestBody(required = false) body: BloodExecRequest?,
	): ApiResult<BloodExecResultVo> =
		ApiResult.ok(service.recycle(id, SecurityUsers.require(), body ?: BloodExecRequest()), message = "已记录血袋回收")

	/** 通用动作完成入口：按动态 action 执行，停用动作会被拒绝。 */
	@PostMapping("/{id}/steps/{action}")
	fun completeStep(
		@PathVariable id: String,
		@PathVariable action: String,
		@Valid @RequestBody(required = false) body: BloodExecRequest?,
	): ApiResult<BloodExecResultVo> =
		ApiResult.ok(
			service.completeStep(id, action, SecurityUsers.require(), body ?: BloodExecRequest()),
			message = "已完成步骤",
		)

}
