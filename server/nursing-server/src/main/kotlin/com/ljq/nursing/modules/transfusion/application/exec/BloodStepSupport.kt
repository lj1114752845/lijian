package com.ljq.nursing.modules.transfusion.application.exec

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.bedside.application.BedsideProof
import com.ljq.nursing.modules.bedside.application.BedsideWorkScope
import com.ljq.nursing.modules.transfusion.api.dto.BloodExecResultVo
import com.ljq.nursing.modules.transfusion.application.BloodBagStatuses
import com.ljq.nursing.modules.transfusion.application.BloodEventCodes
import com.ljq.nursing.modules.transfusion.application.BloodFlowConfigService
import com.ljq.nursing.modules.transfusion.infra.BloodBagJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodFlowStepJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.TransfusionJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Component

/**
 * 输血执行动作共享支撑：血袋加载/闸门、病例收尾、currentAction 推导与入口可用性。
 * 流程动作由配置动态决定；内置常量只用于具有特殊临床语义的分派。
 */
@Component
class BloodStepSupport(
	private val bags: BloodBagJdbcRepository,
	private val transfusions: TransfusionJdbcRepository,
	private val flow: BloodFlowConfigService,
	private val scope: BedsideWorkScope,
) {
	fun requireBag(bagId: String, operator: LoginUser): BloodBagJdbcRepository.BagRow {
		val bag = bags.findById(bagId.trim()) ?: throw BizException.badRequest("血袋不存在")
		scope.assertCureInScope(operator, bag.cureNo)
		return bag
	}

	/** 只允许完成当前待办动作；终态或指针缺失时不允许额外推进。 */
	fun assertCurrentAction(bag: BloodBagJdbcRepository.BagRow, action: String) {
		val next = nextAction(bag)?.uppercase()
		if (next != action.trim().uppercase()) {
			throw BizException.conflict("当前待完成动作为 ${next ?: "无"}，不能直接完成 $action")
		}
	}

	/**
	 * 执行类动作（自定义 EXEC/TOUR）血袋状态闸门：有结论（已完成/取消/作废）的血袋不得再执行并回写 HIS。
	 * 不含已回收：回收后仍可执行 DESTROY（回收→销毁主链）。
	 * 内置步骤另有各自前置（[BloodBagStatuses.canStart] / canObserve / canEnd 等）。
	 */
	fun assertBagExecutable(bag: BloodBagJdbcRepository.BagRow) {
		if (BloodBagStatuses.isTerminal(bag)) {
			throw BizException.conflict("血袋已终止，不能执行后续动作：${WorkStatus.displayName(bag.status)}")
		}
	}

	/** 异常/日志文案里的「血袋现状」：有结论先说结论，否则说环节。 */
	fun stateText(bag: BloodBagJdbcRepository.BagRow): String =
		BloodBagStatuses.stateText(bag.status, bag.stage)

	/** 执行结果：末步（无下一步）统一补结论 1，环节给本次操作后的实际位置。 */
	fun result(bagId: String, stage: String, nextAction: String?): BloodExecResultVo =
		BloodExecResultVo(
			bagId = bagId,
			status = if (nextAction == null) WorkStatus.DONE else WorkStatus.PENDING,
			stage = stage,
			currentAction = nextAction,
			completed = nextAction == null,
		)

	fun proofValue(proofs: List<BedsideProof>, expect: String): String? =
		proofs.firstOrNull { it.expect.equals(expect, ignoreCase = true) }?.value?.trim()?.takeIf { it.isNotEmpty() }

	fun completeCaseIfIdle(bag: BloodBagJdbcRepository.BagRow, operator: LoginUser) {
		if (bags.countActiveByCase(bag.transfusionId) == 0 &&
			transfusions.markCompleted(bag.transfusionId, AuditActor.of(operator)) == 0
		) {
			throw BizException.conflict("输血病例状态已变化，请刷新后重试")
		}
	}

	/** 核血动作是否启用；批量核对入口据此显隐。 */
	fun receiveEnabled(row: BloodBagJdbcRepository.BagRow): Boolean =
		flow.stepByAction(BloodFlowConfigService.CATEGORY, row.flowVersion, BloodEventCodes.RECEIVE) != null

	/** START 动作是否启用双人核对（读 START 的 requireSecondCheck，缺省 true）。 */
	fun startRequiresSecondCheck(row: BloodBagJdbcRepository.BagRow): Boolean {
		val startStep = flow.phaseStep(BloodFlowConfigService.CATEGORY, row.flowVersion, BloodEventCodes.START)
		return flow.secondCheck(startStep, defaultWhenAbsent = true)
	}

	/**
	 * 独立入口的可用条件：血袋当前待办动作命中配置的可用阶段；
	 * 输血反应额外要求病例尚未标记反应。未配置阶段=不限。
	 */
	fun entryAvailable(
		step: BloodFlowStepJdbcRepository.StepRow,
		row: BloodBagJdbcRepository.BagRow,
		currentAction: String?,
	): Boolean {
		if (!stageAllowed(step, row, currentAction)) return false
		return when (step.action.trim().uppercase()) {
			BloodEventCodes.REACTION -> row.transfusionReactionFlag == 0
			else -> true
		}
	}

	/** 阶段限制：未配置=不限；当前待办命中即可用；流程已完成时实际输注过的血袋仍保持可用。 */
	fun stageAllowed(
		step: BloodFlowStepJdbcRepository.StepRow,
		row: BloodBagJdbcRepository.BagRow,
		currentAction: String?,
	): Boolean {
		val stages = flow.availableStages(step)
		if (stages.isEmpty()) return true
		val current = currentAction?.trim()?.uppercase()
		if (current != null) return current in stages
		// 流程已全部完成（current_action 为空）：只要该袋实际开始过输注，入口保持可用，支持迟发反应等。
		return row.startedAt != null
	}

	fun assertEntryStage(step: BloodFlowStepJdbcRepository.StepRow, bag: BloodBagJdbcRepository.BagRow) {
		if (!stageAllowed(step, bag, nextAction(bag))) {
			throw BizException.conflict("当前阶段不可执行「${step.actionName}」")
		}
	}

	/** 前端执行前的扫码项：按动作配置出基础项；双人核对开=true 时补「复核人工牌」。 */
	fun beforeCompleteSteps(
		step: BloodFlowStepJdbcRepository.StepRow?,
		secondCheck: Boolean,
	): List<Map<String, Any?>> {
		if (step == null) return emptyList()
		val steps = flow.parseList(step.scanJson)
			.filterNot { (it["expect"]?.toString() ?: "").startsWith("staff.") }
			.toMutableList()
		if (secondCheck) {
			steps += mapOf("op" to "scan", "label" to "复核人工牌", "expect" to "staff.empNo", "scope" to "task")
		}
		return steps
	}

	fun nextAction(row: BloodBagJdbcRepository.BagRow): String? = deriveNextAction(row)

	/**
	 * 当前待办动作只认 current_action；停用动作跳到其后第一个启用动作。
	 * 空指针表示已无待办，不做旧字段或旧数据回退。
	 */
	fun deriveNextAction(row: BloodBagJdbcRepository.BagRow): String? {
		if (BloodBagStatuses.isTerminal(row)) return null
		val current = row.currentAction?.trim()?.uppercase() ?: return null
		val all = flow.allSteps(BloodFlowConfigService.CATEGORY, row.flowVersion)
		val currentConfig = all.firstOrNull { it.action.equals(current, ignoreCase = true) } ?: return null
		if (currentConfig.enabled && !currentConfig.isEntry) return currentConfig.action
		return all
			.filter { it.enabled && !it.isEntry && it.sortNo > currentConfig.sortNo }
			.minByOrNull { it.sortNo }
			?.action
	}
}
