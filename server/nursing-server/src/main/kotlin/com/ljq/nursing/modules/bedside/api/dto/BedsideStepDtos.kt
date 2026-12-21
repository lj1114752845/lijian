package com.ljq.nursing.modules.bedside.api.dto

import com.ljq.nursing.modules.bedside.application.BedsideProof
import com.ljq.nursing.modules.sheet.application.SheetFillCell
import jakarta.validation.Valid
import jakarta.validation.constraints.Size
import java.time.Instant

/** 统一步骤完成入参（用药/输液/皮试/抽血共用）。 */
data class BedsideStepRequest(
	@field:Size(max = 50)
	val proofs: List<@Valid BedsideProof>? = null,
	val remark: String? = null,
	val payload: Map<String, Any?>? = null,
	/** 输液开始：滴速 / 泵速（受步骤 ui_options.promptRates 控制）。 */
	val dripRate: String? = null,
	val pumpRate: String? = null,
	/** 皮试结果：已归档文书 ID 或直接给明细。 */
	val sheetRecordId: String? = null,
	val details: Map<String, SheetFillCell>? = null,
)

data class BedsideStepResultVo(
	val id: String,
	val status: Int,
	val currentAction: String? = null,
	val nextAction: String? = null,
	val nextActionName: String? = null,
	val completed: Boolean = false,
	val outboundStatus: String? = null,
)

/** 执行事件（时间轴）。 */
data class BedsideEventVo(
	val id: String,
	val category: String,
	val action: String,
	val actionName: String,
	val eventAt: Instant,
	val operEmpNo: String? = null,
	val operName: String? = null,
	val otherEmpNo: String? = null,
	val otherName: String? = null,
	val payload: Map<String, Any?>? = null,
	val outboundStatus: String? = null,
)

/** 双人核对复核人候选（本病区在职，排除本人）。 */
data class BedsideVerifierCandidateVo(
	val empNo: String,
	val name: String?,
)

/** 独立入口（is_entry=1）：不推进主链，页面单独按钮；可同时是文书步骤。 */
data class BedsideEntryVo(
	val action: String,
	val actionName: String,
	val sheetCode: String? = null,
	val sortNo: Int = 0,
	val enabled: Boolean = true,
)
