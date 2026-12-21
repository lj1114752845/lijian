package com.ljq.nursing.modules.med.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.api.dto.BedsideStepRequest
import com.ljq.nursing.modules.bedside.application.BedsideFlowConfigService
import com.ljq.nursing.modules.bedside.application.BedsideOutbound
import com.ljq.nursing.modules.bedside.application.BedsideStepHandler
import com.ljq.nursing.modules.bedside.application.BedsideStepTypes
import com.ljq.nursing.modules.bedside.application.BedsideWorkKinds
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.bedside.application.BedsideWorkStatuses
import com.ljq.nursing.modules.bedside.application.payloadExtract
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.orderexec.application.OrderExecService
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Component

/** 口服/注射：单步 EXEC；核药闸门 + ORDER_EXEC 出站 + 本地 DONE。 */
@Component
class MedStepHandler(
	private val works: BedsideWorkJdbcRepository,
	private val flow: BedsideFlowConfigService,
	private val orderExec: OrderExecService,
) : BedsideStepHandler {
	override val categories: Set<String> = BedsideWorkKinds.MED

	override fun assertCanComplete(work: BedsideWorkRow, step: BedsideFlowStepRow, operator: LoginUser) {
		if (work.category !in BedsideWorkKinds.MED) throw BizException.badRequest("非用药作业，请走对应模块")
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
