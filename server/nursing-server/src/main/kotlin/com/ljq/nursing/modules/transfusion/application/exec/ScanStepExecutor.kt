package com.ljq.nursing.modules.transfusion.application.exec

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exec.PcTaskCompleteGuard
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.transfusion.api.dto.BloodCheckCompleteRequest
import com.ljq.nursing.modules.transfusion.api.dto.BloodExecRequest
import com.ljq.nursing.modules.transfusion.api.dto.BloodExecResultVo
import com.ljq.nursing.modules.transfusion.application.BloodBagStatuses
import com.ljq.nursing.modules.transfusion.application.BloodCheckStatuses
import com.ljq.nursing.modules.transfusion.application.BloodCheckTypes
import com.ljq.nursing.modules.transfusion.application.BloodEventCodes
import com.ljq.nursing.modules.transfusion.application.BloodEventService
import com.ljq.nursing.modules.transfusion.application.BloodFlowConfigService
import com.ljq.nursing.modules.transfusion.application.TransfusionCheckService
import com.ljq.nursing.modules.transfusion.infra.BloodBagJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodCheckJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodFlowStepJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.TransfusionJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate

/**
 * 输血执行 EXEC 类动作：开始/结束/回收内置动作与医院自定义执行动作。
 * HIS 回写一律在本地短事务外；ACK 后事件、核对、血袋与病例推进在同一短事务完成。
 */
@Service
class ScanStepExecutor(
	private val transfusions: TransfusionJdbcRepository,
	private val bags: BloodBagJdbcRepository,
	private val checks: BloodCheckJdbcRepository,
	private val flow: BloodFlowConfigService,
	private val events: BloodEventService,
	private val checkService: TransfusionCheckService,
	private val realtime: RealtimePublisher,
	private val guard: PcTaskCompleteGuard,
	private val support: BloodStepSupport,
	transactionManager: PlatformTransactionManager,
) {
	private val tx = TransactionTemplate(transactionManager)

	fun start(bagId: String, operator: LoginUser, req: BloodExecRequest): BloodExecResultVo {
		guard.assertWebMayComplete()
		val bag = support.requireBag(bagId, operator)
		support.assertCurrentAction(bag, BloodEventCodes.START)
		if (!BloodBagStatuses.canStart(bag)) {
			throw BizException.conflict("当前血袋不可开始输注：${support.stateText(bag)}")
		}
		val step = flow.phaseStep(BloodFlowConfigService.CATEGORY, bag.flowVersion, BloodEventCodes.START)
			?: throw BizException.badRequest("未启用开始输注")
		val requireSecond = support.startRequiresSecondCheck(bag)
		val bedside = checks.findByBagAndType(bag.id, BloodCheckTypes.BEDSIDE)
		val verifierName: String? = if (requireSecond) {
			// 已完成的床旁核对必须先验证结论；未完成的核对只做只读校验，ACK 后才落库。
			if (bedside != null && BloodCheckStatuses.isDone(bedside.status)) {
				checkService.assertBedsideDone(bag.id)
			}
			checkService.verifyStartProofs(bag, operator, req.proofs.orEmpty())
		} else {
			checkService.verifyPhaseProofs(bag, BloodEventCodes.START, req.proofs.orEmpty())
			null
		}
		val actor = AuditActor.of(operator)
		val otherEmpNo = support.proofValue(req.proofs.orEmpty(), "staff.empNo")
			?: support.proofValue(req.proofs.orEmpty(), "task.staffEmpNo")
		val payload = req.payload ?: req.vitals ?: emptyMap()
		val pushed = events.pushConfigured(
			bag = bag,
			step = step,
			actor = actor,
			otherEmpNo = otherEmpNo,
			otherName = verifierName,
			payload = payload,
			remark = req.remark,
		)
		val next = flow.nextPhase(BloodFlowConfigService.CATEGORY, bag.flowVersion, step.action)?.action
		tx.executeWithoutResult {
			events.recordConfigured(
				bag = bag,
				step = step,
				actor = actor,
				pushed = pushed,
				otherEmpNo = otherEmpNo,
				otherName = verifierName,
				payload = payload,
				remark = req.remark,
			)
			if (requireSecond && (bedside == null || !BloodCheckStatuses.isDone(bedside.status))) {
				checkService.completeBedsideAfterAck(
					bag = bag,
					operator = operator,
					req = BloodCheckCompleteRequest(proofs = req.proofs, remark = req.remark),
				)
			}
			if (requireSecond) checkService.assertBedsideDone(bag.id)
			if (bags.markStarted(bag.id, actor.at, next, actor) == 0) {
				throw BizException.conflict("血袋状态已变化，请刷新后重试")
			}
			transfusions.markStarted(bag.transfusionId, actor.at, actor)
			// 未核收直接从已发血开始：关闭遗留的发血核对，避免批量核对列表长期挂单。
			if (bag.receivedAt == null) {
				checks.findByBagAndType(bag.id, BloodCheckTypes.ISSUE)
					?.takeIf { BloodCheckStatuses.isOpen(it.status) }
					?.let { checks.cancelOpen(it.id, actor) }
			}
		}
		realtime.taskChanged(bag.cureNo, op = "BLOOD_START", taskId = bag.id, wardCode = bag.wardCode)
		return support.result(bag.id, BloodBagStatuses.STAGE_STARTED, next)
	}

	fun end(bagId: String, operator: LoginUser, req: BloodExecRequest): BloodExecResultVo {
		guard.assertWebMayComplete()
		val bag = support.requireBag(bagId, operator)
		support.assertCurrentAction(bag, BloodEventCodes.END)
		if (!BloodBagStatuses.canEnd(bag)) {
			throw BizException.conflict("当前血袋不可结束输血：${support.stateText(bag)}")
		}
		val step = flow.phaseStep(BloodFlowConfigService.CATEGORY, bag.flowVersion, BloodEventCodes.END)
			?: throw BizException.badRequest("未启用输血结束")
		val verifier = checkService.assertStepSecondCheck(bag, step, operator, req.proofs.orEmpty())
		checkService.verifyPhaseProofs(bag, step.action, req.proofs.orEmpty())
		val actor = AuditActor.of(operator)
		val otherEmpNo = support.proofValue(req.proofs.orEmpty(), "staff.empNo")
			?: support.proofValue(req.proofs.orEmpty(), "task.staffEmpNo")
		val payload = req.payload ?: emptyMap()
		val pushed = events.pushConfigured(
			bag = bag,
			step = step,
			actor = actor,
			otherEmpNo = otherEmpNo,
			otherName = verifier,
			payload = payload,
			remark = req.remark,
		)
		val next = flow.nextPhase(BloodFlowConfigService.CATEGORY, bag.flowVersion, step.action)?.action
		tx.executeWithoutResult {
			events.recordConfigured(
				bag = bag,
				step = step,
				actor = actor,
				pushed = pushed,
				otherEmpNo = otherEmpNo,
				otherName = verifier,
				payload = payload,
				remark = req.remark,
			)
			if (bags.markEnded(bag.id, actor.at, next, actor) == 0) {
				throw BizException.conflict("血袋状态已变化，请刷新后重试")
			}
			// 多袋病例：仍有其它袋未结束时，病例保持输注中。
			if (bags.countActiveByCase(bag.transfusionId) == 0) {
				transfusions.markEnded(bag.transfusionId, actor.at, actor)
			}
			if (next == null) support.completeCaseIfIdle(bag, operator)
		}
		realtime.taskChanged(bag.cureNo, op = "BLOOD_END", taskId = bag.id, wardCode = bag.wardCode)
		return support.result(bag.id, BloodBagStatuses.STAGE_ENDED, next)
	}

	fun recycle(bagId: String, operator: LoginUser, req: BloodExecRequest): BloodExecResultVo {
		guard.assertWebMayComplete()
		val bag = support.requireBag(bagId, operator)
		support.assertCurrentAction(bag, BloodEventCodes.RECYCLE)
		if (!BloodBagStatuses.canRecycle(bag)) {
			throw BizException.conflict("仅结束后的血袋可回收：${support.stateText(bag)}")
		}
		val step = flow.phaseStep(BloodFlowConfigService.CATEGORY, bag.flowVersion, BloodEventCodes.RECYCLE)
			?: throw BizException.badRequest("未启用血袋回收")
		val verifier = checkService.assertStepSecondCheck(bag, step, operator, req.proofs.orEmpty())
		checkService.verifyPhaseProofs(bag, step.action, req.proofs.orEmpty())
		val actor = AuditActor.of(operator)
		val otherEmpNo = support.proofValue(req.proofs.orEmpty(), "staff.empNo")
			?: support.proofValue(req.proofs.orEmpty(), "task.staffEmpNo")
		val payload = req.payload ?: emptyMap()
		val pushed = events.pushConfigured(
			bag = bag,
			step = step,
			actor = actor,
			otherEmpNo = otherEmpNo,
			otherName = verifier,
			payload = payload,
			remark = req.remark,
		)
		val next = flow.nextPhase(BloodFlowConfigService.CATEGORY, bag.flowVersion, step.action)?.action
		tx.executeWithoutResult {
			events.recordConfigured(
				bag = bag,
				step = step,
				actor = actor,
				pushed = pushed,
				otherEmpNo = otherEmpNo,
				otherName = verifier,
				payload = payload,
				remark = req.remark,
			)
			if (bags.markReturned(bag.id, actor.at, next, actor) == 0) {
				throw BizException.conflict("血袋状态已变化，请刷新后重试")
			}
			if (next == null) support.completeCaseIfIdle(bag, operator)
		}
		realtime.taskChanged(bag.cureNo, op = "BLOOD_RECYCLE", taskId = bag.id, wardCode = bag.wardCode)
		return support.result(bag.id, BloodBagStatuses.STAGE_RETURNED, next)
	}

	/** 医院自定义 EXEC 动作：按配置扫码 + 双核 + ACK/LOCAL 事件后推进 current_action。 */
	fun completeExecStep(
		bag: BloodBagJdbcRepository.BagRow,
		step: BloodFlowStepJdbcRepository.StepRow,
		operator: LoginUser,
		req: BloodExecRequest,
	): BloodExecResultVo {
		guard.assertWebMayComplete()
		support.assertBagExecutable(bag)
		val action = step.action.trim().uppercase()
		val verifier = checkService.assertStepSecondCheck(bag, step, operator, req.proofs.orEmpty())
		checkService.verifyPhaseProofs(bag, action, req.proofs.orEmpty())
		val actor = AuditActor.of(operator)
		val otherEmpNo = support.proofValue(req.proofs.orEmpty(), "staff.empNo")
			?: support.proofValue(req.proofs.orEmpty(), "task.staffEmpNo")
		val payload = req.payload ?: emptyMap()
		val pushed = events.pushConfigured(
			bag = bag,
			step = step,
			actor = actor,
			otherEmpNo = otherEmpNo,
			otherName = verifier,
			payload = payload,
			remark = req.remark,
		)
		val next = flow.nextPhase(BloodFlowConfigService.CATEGORY, bag.flowVersion, action)?.action
		tx.executeWithoutResult {
			events.recordConfigured(
				bag = bag,
				step = step,
				actor = actor,
				pushed = pushed,
				otherEmpNo = otherEmpNo,
				otherName = verifier,
				payload = payload,
				remark = req.remark,
			)
			if (bags.advanceAction(bag.id, action, next, actor) == 0) {
				throw BizException.conflict("血袋状态已变化，请刷新后重试")
			}
			if (next == null) support.completeCaseIfIdle(bag, operator)
		}
		realtime.taskChanged(bag.cureNo, op = "BLOOD_$action", taskId = bag.id, wardCode = bag.wardCode)
		return support.result(bag.id, bag.stage, next)
	}
}
