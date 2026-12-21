package com.ljq.nursing.modules.bedside.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.bedside.api.dto.BedsideStepRequest
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.orderexec.application.OrderExecService
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Component

/**
 * 护理治疗两类（CARE_OP / CARE_OP_SCAN）通用处理器。
 * 类别由 adapter 入站定，护理只认标准码；**扫码内容完全由流程配置（scan_json）驱动，此处不硬编码**——
 * "有器具码≠一定扫器具"，CARE_OP_SCAN 的流程也可配成不扫物品。
 * 单步 EXEC：按 his_writeback 配置回写标准消息 + 本地 DONE；无后续步骤。
 */
@Component
class CareOpStepHandler(
	private val works: BedsideWorkJdbcRepository,
	private val flow: BedsideFlowConfigService,
	private val orderExec: OrderExecService,
) : BedsideStepHandler {
	override val categories: Set<String> = setOf(BedsideWorkKinds.CARE_OP, BedsideWorkKinds.CARE_OP_SCAN)

	override fun assertCanComplete(work: BedsideWorkRow, step: BedsideFlowStepRow, operator: LoginUser) {
		if (BedsideWorkKinds.normalize(work.category) !in categories) throw BizException.badRequest("非护理治疗作业")
		if (!BedsideWorkStatuses.canExecute(work.status)) {
			throw BizException.conflict("作业状态不可完成：${WorkStatus.displayName(work.status)}")
		}
	}

	override fun outbound(
		work: BedsideWorkRow,
		step: BedsideFlowStepRow,
		actor: AuditActor,
		req: BedsideStepRequest,
		nextStep: String?,
	): BedsideOutbound? {
		if (!flow.outboundEnabled(step)) return null
		val details = if (BedsideStepTypes.isRecord(step.stepType)) payloadExtract(req.payload).orEmpty() else emptyMap()
		return BedsideOutbound {
			orderExec.pushBedsideStep(work, step.action, step.actionName, execTimes = 1, actor = actor, details = details)
		}
	}

	override fun apply(
		work: BedsideWorkRow,
		step: BedsideFlowStepRow,
		operator: LoginUser,
		req: BedsideStepRequest,
		actor: AuditActor,
		nextStep: String?,
		outboundResult: Any?,
	): Boolean {
		// 末步之外只推指针；终态由 BedsideStepService 在 nextStep 为空时统一附加
		if (nextStep != null) {
			val n = works.advanceStep(work.id, work.currentAction, nextStep, actor)
			if (n == 0) throw BizException.conflict("作业状态已变化")
		}
		return nextStep == null
	}
}
