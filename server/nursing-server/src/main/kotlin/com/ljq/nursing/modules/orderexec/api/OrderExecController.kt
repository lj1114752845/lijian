package com.ljq.nursing.modules.orderexec.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.orderexec.domain.OrderReviewStatuses
import com.ljq.nursing.modules.orderexec.api.dto.HisOrderVo
import com.ljq.nursing.modules.orderexec.api.dto.ReviewOrderRequest
import com.ljq.nursing.modules.orderexec.api.dto.ReviewOrderResultVo
import com.ljq.nursing.modules.orderexec.application.OrderExecService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import jakarta.validation.Valid
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/orders")
@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_ORDERS}')")
class OrderExecController(
	private val orderExecService: OrderExecService,
) {
	@GetMapping
	fun list(@RequestParam cureNo: String): ApiResult<List<HisOrderVo>> {
		return ApiResult.ok(orderExecService.listOrders(SecurityUsers.require(), cureNo))
	}

	@PostMapping("/{hisOrderId}/review")
	fun review(
		@PathVariable hisOrderId: String,
		@Valid @RequestBody request: ReviewOrderRequest,
	): ApiResult<ReviewOrderResultVo> {
		val r = orderExecService.reviewOrder(SecurityUsers.require(), hisOrderId, request)
		val multi = (r.comboId ?: "").isNotBlank() && r.hisOrderIds.size > 1
		val approved = r.reviewStatus.equals(OrderReviewStatuses.APPROVED, ignoreCase = true)
		val tip = when {
			approved && multi -> "整组审核已通过"
			approved -> "审核已通过"
			multi -> "整组已退回"
			else -> "已退回"
		}
		return ApiResult.ok(r, tip)
	}
}
