package com.ljq.nursing.modules.transfusion.application.exec

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exec.PcTaskCompleteGuard
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.transfusion.api.dto.BloodExecRequest
import com.ljq.nursing.modules.transfusion.api.dto.BloodExecResultVo
import com.ljq.nursing.modules.transfusion.application.BloodBagStatuses
import com.ljq.nursing.modules.transfusion.application.BloodEventCodes
import com.ljq.nursing.modules.transfusion.application.BloodEventService
import com.ljq.nursing.modules.transfusion.application.BloodFlowConfigService
import com.ljq.nursing.modules.transfusion.application.TransfusionCheckService
import com.ljq.nursing.modules.transfusion.infra.BloodBagJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodFlowStepJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.time.Instant

/**
 * 输血执行 TOUR 类动作：开始后/结束后观察与任意配置巡视节点。
 * 时长闸门与基准时间按配置计算；ACK/LOCAL 事件与状态推进在同一短事务完成。
 */
@Service
class TourStepExecutor(
	private val bags: BloodBagJdbcRepository,
	private val flow: BloodFlowConfigService,
	private val events: BloodEventService,
	private val checkService: TransfusionCheckService,
	private val realtime: RealtimePublisher,
	private val guard: PcTaskCompleteGuard,
	private val support: BloodStepSupport,
	transactionManager: PlatformTransactionManager,
) {
	private val tx = TransactionTemplate(transactionManager)

	/** 开始后 N 分钟观察（时长来自动作 ui_options.intervalMinutes，默认 15）。 */
	fun observe(bagId: String, operator: LoginUser, req: BloodExecRequest): BloodExecResultVo {
		guard.assertWebMayComplete()
		val bag = support.requireBag(bagId, operator)
		support.assertCurrentAction(bag, BloodEventCodes.OBSERVE)
		if (!BloodBagStatuses.canObserve(bag)) {
			throw BizException.conflict("当前血袋不可做开始后观察：${support.stateText(bag)}")
		}
		val step = flow.phaseStep(BloodFlowConfigService.CATEGORY, bag.flowVersion, BloodEventCodes.OBSERVE)
			?: throw BizException.badRequest("未启用开始后观察")
		assertIntervalReady(step, bag.startedAt, step.actionName)
		val verifier = checkService.assertStepSecondCheck(bag, step, operator, req.proofs.orEmpty())
		checkService.verifyPhaseProofs(bag, step.action, req.proofs.orEmpty())
		val payload = tourPayload(step, req)
		val actor = AuditActor.of(operator)
		val otherEmpNo = support.proofValue(req.proofs.orEmpty(), "staff.empNo")
			?: support.proofValue(req.proofs.orEmpty(), "task.staffEmpNo")
		val pushed = events.pushConfigured(bag, step, actor, otherEmpNo, verifier, payload, req.remark)
		val next = flow.nextPhase(BloodFlowConfigService.CATEGORY, bag.flowVersion, step.action)?.action
		tx.executeWithoutResult {
			events.recordConfigured(bag, step, actor, pushed, otherEmpNo, verifier, payload, req.remark)
			if (bags.advanceAction(bag.id, step.action, next, actor) == 0) {
				throw BizException.conflict("血袋状态已变化，请刷新后重试")
			}
			if (next == null) support.completeCaseIfIdle(bag, operator)
		}
		realtime.taskChanged(bag.cureNo, op = "BLOOD_OBSERVE", taskId = bag.id, wardCode = bag.wardCode)
		return support.result(bag.id, BloodBagStatuses.STAGE_STARTED, next)
	}

	/** 结束后 N 分钟观察（时长来自动作 ui_options.intervalMinutes，默认 15）。 */
	fun postObserve(bagId: String, operator: LoginUser, req: BloodExecRequest): BloodExecResultVo {
		guard.assertWebMayComplete()
		val bag = support.requireBag(bagId, operator)
		support.assertCurrentAction(bag, BloodEventCodes.POST_OBSERVE)
		if (!BloodBagStatuses.canPostEnd(bag)) {
			throw BizException.conflict("仅结束后的血袋可做结束后观察：${support.stateText(bag)}")
		}
		val step = flow.phaseStep(BloodFlowConfigService.CATEGORY, bag.flowVersion, BloodEventCodes.POST_OBSERVE)
			?: throw BizException.badRequest("未启用结束后观察")
		assertIntervalReady(step, bag.endedAt, step.actionName)
		val verifier = checkService.assertStepSecondCheck(bag, step, operator, req.proofs.orEmpty())
		checkService.verifyPhaseProofs(bag, step.action, req.proofs.orEmpty())
		val payload = tourPayload(step, req)
		val actor = AuditActor.of(operator)
		val otherEmpNo = support.proofValue(req.proofs.orEmpty(), "staff.empNo")
			?: support.proofValue(req.proofs.orEmpty(), "task.staffEmpNo")
		val pushed = events.pushConfigured(bag, step, actor, otherEmpNo, verifier, payload, req.remark)
		val next = flow.nextPhase(BloodFlowConfigService.CATEGORY, bag.flowVersion, step.action)?.action
		tx.executeWithoutResult {
			events.recordConfigured(bag, step, actor, pushed, otherEmpNo, verifier, payload, req.remark)
			if (bags.advanceAction(bag.id, step.action, next, actor) == 0) {
				throw BizException.conflict("血袋状态已变化，请刷新后重试")
			}
			if (next == null) support.completeCaseIfIdle(bag, operator)
		}
		realtime.taskChanged(bag.cureNo, op = "BLOOD_POST_OBSERVE", taskId = bag.id, wardCode = bag.wardCode)
		return support.result(bag.id, BloodBagStatuses.STAGE_ENDED, next)
	}

	/**
	 * 通用巡视动作：时长闸门 + 双核 + 扫码 + ACK/LOCAL 事件 + 推进，与具体 action 无关。
	 * 基准时间按配置位置取：排在 END 之前用开始输注时间，之后用输血结束时间。
	 */
	fun completeTourStep(
		bag: BloodBagJdbcRepository.BagRow,
		step: BloodFlowStepJdbcRepository.StepRow,
		operator: LoginUser,
		req: BloodExecRequest,
	): BloodExecResultVo {
		guard.assertWebMayComplete()
		support.assertBagExecutable(bag)
		val beforeEnd = isBeforeEnd(bag, step)
		if (beforeEnd) {
			if (!BloodBagStatuses.canObserve(bag)) {
				throw BizException.conflict("当前血袋不可做${step.actionName}：${support.stateText(bag)}")
			}
		} else if (!BloodBagStatuses.canPostEnd(bag)) {
			throw BizException.conflict("仅结束后的血袋可做${step.actionName}：${support.stateText(bag)}")
		}
		assertIntervalReady(step, if (beforeEnd) bag.startedAt else bag.endedAt, step.actionName)
		val verifier = checkService.assertStepSecondCheck(bag, step, operator, req.proofs.orEmpty())
		checkService.verifyPhaseProofs(bag, step.action, req.proofs.orEmpty())
		val payload = tourPayload(step, req)
		val actor = AuditActor.of(operator)
		val otherEmpNo = support.proofValue(req.proofs.orEmpty(), "staff.empNo")
			?: support.proofValue(req.proofs.orEmpty(), "task.staffEmpNo")
		val pushed = events.pushConfigured(bag, step, actor, otherEmpNo, verifier, payload, req.remark)
		val next = flow.nextPhase(BloodFlowConfigService.CATEGORY, bag.flowVersion, step.action)?.action
		tx.executeWithoutResult {
			events.recordConfigured(bag, step, actor, pushed, otherEmpNo, verifier, payload, req.remark)
			if (bags.advanceAction(bag.id, step.action, next, actor) == 0) {
				throw BizException.conflict("血袋状态已变化，请刷新后重试")
			}
			if (next == null) support.completeCaseIfIdle(bag, operator)
		}
		realtime.taskChanged(bag.cureNo, op = "BLOOD_${step.action}", taskId = bag.id, wardCode = bag.wardCode)
		return support.result(bag.id, bag.stage, next)
	}

	private fun tourPayload(step: BloodFlowStepJdbcRepository.StepRow, req: BloodExecRequest): Map<String, Any?> {
		val payload = linkedMapOf<String, Any?>()
		payload["intervalMinutes"] = flow.intervalMinutes(step)
		req.vitals?.let { payload["vitals"] = it }
		req.payload?.let { payload.putAll(it) }
		return payload
	}

	/** 该动作排在输血结束（END）之前？决定巡视基准时间取开始还是结束。 */
	private fun isBeforeEnd(
		bag: BloodBagJdbcRepository.BagRow,
		step: BloodFlowStepJdbcRepository.StepRow,
	): Boolean {
		val endSort = flow.allSteps(BloodFlowConfigService.CATEGORY, bag.flowVersion)
			.firstOrNull { it.action.equals(BloodEventCodes.END, ignoreCase = true) }?.sortNo
			?: return true
		return step.sortNo < endSort
	}

	/** 观察时长闸门：ui_options.enforceInterval=true（缺省）时，未满 intervalMinutes 不允许执行。 */
	private fun assertIntervalReady(
		step: BloodFlowStepJdbcRepository.StepRow,
		baseAt: Instant?,
		label: String,
	) {
		if (!flow.enforceInterval(step)) return
		val base = baseAt ?: return
		val minutes = flow.intervalMinutes(step)
		val readyAt = base.plusSeconds(minutes * 60L)
		val now = Instant.now()
		if (!now.isBefore(readyAt)) return
		val remainMinutes = (Duration.between(now, readyAt).seconds + 59) / 60
		throw BizException.conflict("${label}须满 $minutes 分钟，还需约 $remainMinutes 分钟")
	}
}
