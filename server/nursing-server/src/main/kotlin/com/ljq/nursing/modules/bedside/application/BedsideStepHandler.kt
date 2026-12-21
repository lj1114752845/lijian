package com.ljq.nursing.modules.bedside.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.bedside.api.dto.BedsideStepRequest
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.security.web.LoginUser

/** 一次标准消息投递；返回值交给 apply，用于皮试结果回写镜像。 */
data class BedsideOutbound(
	val push: () -> Any?,
)

internal fun payloadExtract(payload: Map<String, Any?>?): Map<String, Any?>? {
	val raw = payload?.get("extract") as? Map<*, *> ?: return null
	return raw.entries.associate { (key, value) -> key.toString() to value }
}

/**
 * 步骤业务处理器：流程骨架（指针/扫码/双核/事件/推进）由 [BedsideStepService] 统一负责，
 * 各作业类型只提供自己的前置校验、出站与落库语义。
 */
interface BedsideStepHandler {
	val categories: Set<String>

	/** 状态与业务前置（核药、成组、阶段校验）；不通过直接抛 BizException。 */
	fun assertCanComplete(work: BedsideWorkRow, step: BedsideFlowStepRow, operator: LoginUser)

	/** 出站动作；null 表示本地步骤不出站。[nextStep] 为空表示本步即最后一步。 */
	fun outbound(
		work: BedsideWorkRow,
		step: BedsideFlowStepRow,
		actor: AuditActor,
		req: BedsideStepRequest,
		nextStep: String?,
	): BedsideOutbound?

	/** 事件载荷（进入 lmn_bedside_event.payload_json）。 */
	fun eventPayload(
		work: BedsideWorkRow,
		step: BedsideFlowStepRow,
		req: BedsideStepRequest,
	): Map<String, Any?> = req.payload.orEmpty()

	/** 事务内落库：状态 / payload / 指针；返回作业是否已完结。 */
	fun apply(
		work: BedsideWorkRow,
		step: BedsideFlowStepRow,
		operator: LoginUser,
		req: BedsideStepRequest,
		actor: AuditActor,
		nextStep: String?,
		outboundResult: Any?,
	): Boolean
}
