package com.ljq.nursing.modules.orderexec.api.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant

data class HisOrderVo(
	val hisOrderId: String,
	val comboId: String? = null,
	val comboSeq: Int? = null,
	val recipeId: String? = null,
	val recipeSeq: String? = null,
	val cureNo: String,
	val orderClass: String,
	val orderStatus: String? = null,
	val itemCode: String? = null,
	val itemName: String? = null,
	val dose: String? = null,
	val doseUnit: String? = null,
	val freqCode: String? = null,
	val freqName: String? = null,
	val routeCode: String? = null,
	val routeName: String? = null,
	val startTime: Instant? = null,
	val longTempFlag: String? = null,
	val orderTime: Instant? = null,
	val skinTestRequired: Boolean = false,
	val skinTestResult: String? = null,
	val reviewStatus: String = "PENDING",
	val reviewTime: Instant? = null,
	val reviewerId: String? = null,
	val reviewerName: String? = null,
	val reviewRemark: String? = null,
	val reviewChanged: Boolean = false,
	val reviewPriorItem: String? = null,
	val applyNo: String? = null,
	val applyStatus: String? = null,
	val applyStatusRaw: String? = null,
)

data class ReviewOrderRequest(
	/** APPROVED / REJECTED */
	@field:NotBlank(message = "请指定审核结果")
	@field:Size(max = 16)
	val result: String = "",
	@field:Size(max = 500, message = "备注过长")
	val remark: String? = null,
)

data class ReviewOrderResultVo(
	val hisOrderId: String,
	val comboId: String? = null,
	val hisOrderIds: List<String> = emptyList(),
	val reviewStatus: String,
	val outboundStatus: String,
	val outboundRequestId: String,
	val outboundError: String? = null,
)

