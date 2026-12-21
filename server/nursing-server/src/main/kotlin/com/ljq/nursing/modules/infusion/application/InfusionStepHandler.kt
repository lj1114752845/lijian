package com.ljq.nursing.modules.infusion.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.bedside.api.dto.BedsideStepRequest
import com.ljq.nursing.modules.bedside.application.BedsideFlowConfigService
import com.ljq.nursing.modules.bedside.application.BedsideOutbound
import com.ljq.nursing.modules.bedside.application.BedsideScanSupport
import com.ljq.nursing.modules.bedside.application.BedsideStepCodes
import com.ljq.nursing.modules.bedside.application.BedsideStepHandler
import com.ljq.nursing.modules.bedside.application.BedsideStepTypes
import com.ljq.nursing.modules.bedside.application.BedsideWorkKinds
import com.ljq.nursing.modules.bedside.application.BedsideWorkStatuses
import com.ljq.nursing.modules.bedside.application.InfusionPhases
import com.ljq.nursing.modules.bedside.application.payloadExtract
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.his.application.HisTaskPayloadKeys
import com.ljq.nursing.modules.orderexec.application.OrderExecService
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Component

/**
 * 输液：START（OPEN→INFUSING）→ END（INFUSING→DONE）。
 * 成组输液共用一条作业，完成时同 comboId 的成员一起推进；出站按 comboMembers 逐条回写。
 * END 停用时 START 即最后一步，一次出站带 execTimes=2。
 */
@Component
class InfusionStepHandler(
	private val works: BedsideWorkJdbcRepository,
	private val flow: BedsideFlowConfigService,
	private val scans: BedsideScanSupport,
	private val orderExec: OrderExecService,
	private val mapper: ObjectMapper,
) : BedsideStepHandler {
	override val categories: Set<String> = setOf(BedsideWorkKinds.INFUSION)

	override fun assertCanComplete(work: BedsideWorkRow, step: BedsideFlowStepRow, operator: LoginUser) {
		if (work.category != BedsideWorkKinds.INFUSION) throw BizException.badRequest("非输液作业")
		// 是否已开始看 payload.infusionPhase，status 只有「未完成(-1)/终态」
		val started = started(work)
		when {
			step.action.equals(BedsideStepCodes.START, ignoreCase = true) -> {
				if (started) throw BizException.conflict("输液已开始，不能重复开始")
			}
			step.action.equals(BedsideStepCodes.END, ignoreCase = true) -> {
				if (!started) throw BizException.badRequest("未开始的输液不能结束")
			}
			else -> {
				if (!BedsideWorkStatuses.canExecute(work.status)) {
					throw BizException.conflict("作业状态不可执行：${WorkStatus.displayName(work.status)}")
				}
			}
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
		// END 或 START 即末步（END 已停用）时，一次出站表达「开始+结束」
		val execTimes = if (step.action.equals(BedsideStepCodes.END, ignoreCase = true) || nextStep == null) 2 else 1
		val details = if (BedsideStepTypes.isRecord(step.stepType)) payloadExtract(req.payload).orEmpty() else emptyMap()
		return BedsideOutbound {
			orderExec.pushBedsideStep(work, step.action, step.actionName, execTimes, actor, details)
		}
	}

	override fun eventPayload(
		work: BedsideWorkRow,
		step: BedsideFlowStepRow,
		req: BedsideStepRequest,
	): Map<String, Any?> {
		val out = linkedMapOf<String, Any?>()
		req.payload?.let { out.putAll(it) }
		req.dripRate?.trim()?.takeIf { it.isNotEmpty() }?.let { out["dripRate"] = it }
		req.pumpRate?.trim()?.takeIf { it.isNotEmpty() }?.let { out["pumpRate"] = it }
		return out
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
		val isStart = step.action.equals(BedsideStepCodes.START, ignoreCase = true)
		val isEnd = step.action.equals(BedsideStepCodes.END, ignoreCase = true)
		// 终态只在末步附加：END 之后若还配了步骤（观察等），本步只推进指针、保持未完成
		val closeNow = nextStep == null
		if (!isStart && !isEnd) {
			// 末步保留原指针，由统一执行器在同一状态闸门上补终态。
			val n = works.advanceStep(work.id, work.currentAction, if (closeNow) work.currentAction else nextStep, actor)
			if (n == 0) throw BizException.conflict("作业状态已变化")
			return closeNow
		}
		// START 找同组未开始的成员；END 找同组已在输注的成员
		val mates = comboMates(work, startedExpected = !isStart)
		for (mate in mates) {
			val payload = patchPayload(
				mate.payload,
				phase = if (isStart && !closeNow) InfusionPhases.INFUSING else InfusionPhases.ENDED,
				startedAt = if (isStart) actor.at.toString() else null,
				endedAt = if (!isStart || closeNow) actor.at.toString() else null,
				dripRate = if (isStart) req.dripRate?.trim()?.takeIf { it.isNotEmpty() } else null,
				pumpRate = if (isStart) req.pumpRate?.trim()?.takeIf { it.isNotEmpty() } else null,
				startEmpNo = if (isStart) actor.empNo else null,
				startEmpName = if (isStart) actor.name else null,
				endEmpNo = if (isStart) null else actor.empNo,
				endEmpName = if (isStart) null else actor.name,
			)
			val n = works.updateProgress(
				id = mate.id,
				expectedAction = mate.currentAction,
				actor = actor,
				payload = payload,
				currentAction = if (closeNow) mate.currentAction else nextStep,
				startedAt = if (isStart) actor.at else null,
				endedAt = if (!isStart || closeNow) actor.at else null,
			)
			if (n == 0) throw BizException.conflict("作业状态已变化")
			// 末步保留原指针供 markDone 做第二次 CAS；主作业由统一执行器收尾。
			if (closeNow && mate.id != work.id && works.markDone(mate.id, mate.currentAction, actor) == 0) {
				throw BizException.conflict("作业状态已变化")
			}
		}
		return closeNow
	}

	/** 同 comboId 且输注阶段符合预期的成组输液作业；无 combo 则仅自身。 */
	private fun comboMates(row: BedsideWorkRow, startedExpected: Boolean): List<BedsideWorkRow> {
		val comboId = comboId(row) ?: return listOf(row)
		val peers = works.listByCureNo(
			row.cureNo,
			status = BedsideWorkStatuses.BUCKET_PENDING,
			kinds = listOf(BedsideWorkKinds.INFUSION),
		)
		val mates = peers.filter { mate ->
			comboId(mate)?.equals(comboId, ignoreCase = true) == true && started(mate) == startedExpected
		}
		return if (mates.any { it.id == row.id }) mates else mates + row
	}

	private fun comboId(row: BedsideWorkRow): String? =
		scans.payloadText(row.payload, HisTaskPayloadKeys.COMBO_ID)?.trim()?.takeIf { it.isNotEmpty() }

	private fun started(row: BedsideWorkRow): Boolean =
		scans.payloadText(row.payload, HisTaskPayloadKeys.INFUSION_PHASE)
			?.trim()?.equals(InfusionPhases.INFUSING, ignoreCase = true) == true

	private fun patchPayload(
		raw: String?,
		phase: String? = null,
		startedAt: String? = null,
		endedAt: String? = null,
		dripRate: String? = null,
		pumpRate: String? = null,
		startEmpNo: String? = null,
		startEmpName: String? = null,
		endEmpNo: String? = null,
		endEmpName: String? = null,
	): String {
		val root = try {
			if (raw.isNullOrBlank()) mapper.createObjectNode()
			else mapper.readTree(raw).deepCopy()
		} catch (_: Exception) {
			mapper.createObjectNode()
		}
		phase?.let { root.put(HisTaskPayloadKeys.INFUSION_PHASE, it) }
		startedAt?.let { root.put(HisTaskPayloadKeys.INFUSION_STARTED_AT, it) }
		endedAt?.let { root.put(HisTaskPayloadKeys.INFUSION_ENDED_AT, it) }
		dripRate?.let { root.put("dripRate", it) }
		pumpRate?.let { root.put("pumpRate", it) }
		startEmpNo?.let { root.put("startEmpNo", it) }
		startEmpName?.let { root.put("startEmpName", it) }
		endEmpNo?.let { root.put("endEmpNo", it) }
		endEmpName?.let { root.put("endEmpName", it) }
		return mapper.writeValueAsString(root)
	}
}
