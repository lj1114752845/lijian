package com.ljq.nursing.modules.lab.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.bedside.api.dto.BedsideStepRequest
import com.ljq.nursing.modules.bedside.application.BedsideFlowConfigService
import com.ljq.nursing.modules.bedside.application.BedsideOutbound
import com.ljq.nursing.modules.bedside.application.BedsideStepHandler
import com.ljq.nursing.modules.bedside.application.BedsideStepTypes
import com.ljq.nursing.modules.bedside.application.BedsideWorkKinds
import com.ljq.nursing.modules.bedside.application.BedsideWorkStatuses
import com.ljq.nursing.modules.bedside.application.payloadExtract
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.orderexec.application.OrderExecService
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Component

/**
 * 标本采集：EXEC 采集（ORDER_EXEC 回写）→ SEND 送检（本地交接，默认不出站）。
 * 送检参照 HIRP011 014 语义；厂方该节点为 LIS/物流读事件、无护理写 API，故 SEND 默认本地，
 * 院方如有交接写事件可配置 his_writeback。单步配置（无 SEND）时 EXEC 直接 DONE。
 */
@Component
class LabStepHandler(
	private val works: BedsideWorkJdbcRepository,
	private val flow: BedsideFlowConfigService,
	private val orderExec: OrderExecService,
) : BedsideStepHandler {
	override val categories: Set<String> = setOf(BedsideWorkKinds.SPECIMEN)

	override fun assertCanComplete(work: BedsideWorkRow, step: BedsideFlowStepRow, operator: LoginUser) {
		if (work.category != BedsideWorkKinds.SPECIMEN) throw BizException.badRequest("非标本采集作业")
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
		// 采集后还有送检等节点：只推进指针，保持未完成；终态由执行器在末步统一附加
		if (nextStep != null) {
			val n = works.advanceStep(work.id, work.currentAction, nextStep, actor)
			if (n == 0) throw BizException.conflict("作业状态已变化")
		}
		return nextStep == null
	}
}
