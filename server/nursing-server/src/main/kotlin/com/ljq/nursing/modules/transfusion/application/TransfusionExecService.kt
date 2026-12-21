package com.ljq.nursing.modules.transfusion.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exec.PcTaskCompleteGuard
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.application.BedsideWorkScope
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.sheet.application.SheetFillCell
import com.ljq.nursing.modules.sheet.application.extract.SheetExtractService
import com.ljq.nursing.modules.bedside.application.BedsideProof
import com.ljq.nursing.modules.transfusion.api.dto.BloodBagVo
import com.ljq.nursing.modules.transfusion.api.dto.BloodEventVo
import com.ljq.nursing.modules.transfusion.api.dto.BloodExecRequest
import com.ljq.nursing.modules.transfusion.api.dto.BloodExecResultVo
import com.ljq.nursing.modules.transfusion.api.dto.TransfusionDetailVo
import com.ljq.nursing.modules.transfusion.api.dto.TransfusionVo
import com.ljq.nursing.modules.transfusion.application.exec.BloodStepSupport
import com.ljq.nursing.modules.transfusion.application.exec.BloodVoMapper
import com.ljq.nursing.modules.transfusion.application.exec.PreparedBloodStep
import com.ljq.nursing.modules.transfusion.application.exec.RecordStepExecutor
import com.ljq.nursing.modules.transfusion.application.exec.ScanStepExecutor
import com.ljq.nursing.modules.transfusion.application.exec.TourStepExecutor
import com.ljq.nursing.modules.transfusion.infra.BloodBagJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodCheckJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.TransfusionJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import java.math.BigDecimal

/**
 * 输血执行：线性步骤链由流程配置决定（EXEC / TOUR / RECORD 均按 sort_no 推进）。
 * 当前动作由 lmn_blood_bag.current_action 记录，停用动作自动跳过。
 * 文书步骤（RECORD）只能通过文书归档联动提交：事务外 ACK，归档、事件、抽数快照与推进同一短事务。
 * 外部 HIS 事件码只在 adapter 层转换，本域只使用内部步骤语义。
 *
 * 本类为门面：动作逻辑按类型委托——
 * EXEC → [ScanStepExecutor]、TOUR → [TourStepExecutor]、RECORD/独立入口 → [RecordStepExecutor]；
 * 共享闸门/推导见 [BloodStepSupport]，VO 映射见 [BloodVoMapper]。
 * EXEC/TOUR 各自使用 TransactionTemplate；文书动作由 SheetAssessmentService 的归档事务统一承载。
 */
@Service
class TransfusionExecService(
	private val transfusions: TransfusionJdbcRepository,
	private val bags: BloodBagJdbcRepository,
	private val checks: BloodCheckJdbcRepository,
	private val flow: BloodFlowConfigService,
	private val events: BloodEventService,
	private val checkService: TransfusionCheckService,
	private val scope: BedsideWorkScope,
	private val realtime: RealtimePublisher,
	private val guard: PcTaskCompleteGuard,
	private val sheetExtract: SheetExtractService,
	private val mapper: ObjectMapper,
	transactionManager: PlatformTransactionManager,
) {
	private val support = BloodStepSupport(bags, transfusions, flow, scope)
	private val voMapper = BloodVoMapper(flow, support)
	private val scanSteps = ScanStepExecutor(
		transfusions, bags, checks, flow, events, checkService, realtime, guard, support, transactionManager,
	)
	private val tourSteps = TourStepExecutor(
		bags, flow, events, checkService, realtime, guard, support, transactionManager,
	)
	private val recordSteps = RecordStepExecutor(
		transfusions, bags, flow, events, checkService, realtime,
		sheetExtract, mapper, support,
	)

	fun listByWard(user: LoginUser, wardCode: String, stage: String?, myPatients: Boolean = false): List<BloodBagVo> {
		val ward = wardCode.trim()
		if (ward.isEmpty()) throw BizException.badRequest("病区不能为空")
		scope.assertWardInScope(user, ward)
		return bags.listByWard(
			scope.wardKeys(ward),
			stage,
			viewerEmpNo = user.empNo,
			myPatients = myPatients,
		).map { toBagVo(it) }
	}

	fun listByCure(user: LoginUser, cureNo: String, stage: String?): List<BloodBagVo> {
		val cure = cureNo.trim()
		if (cure.isEmpty()) throw BizException.badRequest("诊疗号不能为空")
		scope.assertCureInScope(user, cure)
		return bags.listByCure(cure, stage).map { toBagVo(it) }
	}

	fun detail(user: LoginUser, transfusionId: String): TransfusionDetailVo {
		val row = transfusions.findById(transfusionId.trim()) ?: throw BizException.badRequest("输血病例不存在")
		scope.assertCureInScope(user, row.cureNo)
		val bagRows = bags.listByTransfusion(row.id)
		val checkRows = bagRows.flatMap { checks.listByBag(it.id) }
		val caseEvents = events.listByCase(row.id)
		val executedActions = caseEvents.map { it.action.trim().uppercase() }.toSet()
		val displaySteps = flow.allSteps(BloodFlowConfigService.CATEGORY, row.flowVersion).filter {
			it.enabled || it.action.trim().uppercase() in executedActions
		}
		return TransfusionDetailVo(
			transfusion = toVo(row),
			bags = bagRows.map { toBagVo(it) },
			checks = checkRows.map { checkService.toVo(it) },
			events = caseEvents,
			flowSteps = displaySteps.filterNot { it.isEntry }.map { flow.toVo(it) },
			entries = displaySteps.filter { it.isEntry }.sortedBy { it.sortNo }.map { flow.toVo(it) },
		)
	}

	/**
	 * 通用动作完成入口：按动态 action 分派。
	 * - 线性动作（EXEC/TOUR/RECORD）：必须是当前待完成动作；
	 * - 独立入口（is_entry=1）：不推进主链，按入口语义单独执行（可同时是文书动作）。
	 * 路由：POST /api/blood/bags/{id}/steps/{action}
	 */
	fun completeStep(bagId: String, action: String, operator: LoginUser, req: BloodExecRequest): BloodExecResultVo {
		val code = action.trim().uppercase()
		val bag = support.requireBag(bagId, operator)
		val step = flow.stepByAction(BloodFlowConfigService.CATEGORY, bag.flowVersion, code)
			?: throw BizException.badRequest("输血流程未启用动作：$code")
		if (step.isEntry) {
			return recordSteps.completeEntryStep(bag, step)
		}
		support.assertCurrentAction(bag, code)
		return when {
			code == BloodEventCodes.RECEIVE -> checkService.completeReceipt(bag, operator, req)
			code == BloodEventCodes.START -> start(bagId, operator, req)
			code == BloodEventCodes.OBSERVE -> observe(bagId, operator, req)
			code == BloodEventCodes.END -> end(bagId, operator, req)
			code == BloodEventCodes.POST_OBSERVE -> postObserve(bagId, operator, req)
			code == BloodEventCodes.RECYCLE -> recycle(bagId, operator, req)
			step.stepType.equals("RECORD", ignoreCase = true) -> recordSteps.completeRecordStep(bag, step)
			// 任意 TOUR 节点（含配置里新增的巡视）走通用逻辑，不要求 action 命中内置码
			step.stepType.equals("TOUR", ignoreCase = true) -> tourSteps.completeTourStep(bag, step, operator, req)
			// 医院自定义的特殊执行步骤（EXEC）走通用逻辑
			step.stepType.equals("EXEC", ignoreCase = true) -> scanSteps.completeExecStep(bag, step, operator, req)
			else -> throw BizException.badRequest("不支持在线性流程中完成动作：$code")
		}
	}

	fun start(bagId: String, operator: LoginUser, req: BloodExecRequest): BloodExecResultVo =
		scanSteps.start(bagId, operator, req)

	/** 开始后 N 分钟观察（时长来自步骤 ui_options.intervalMinutes，默认 15）。 */
	fun observe(bagId: String, operator: LoginUser, req: BloodExecRequest): BloodExecResultVo =
		tourSteps.observe(bagId, operator, req)

	fun end(bagId: String, operator: LoginUser, req: BloodExecRequest): BloodExecResultVo =
		scanSteps.end(bagId, operator, req)

	/** 结束后 N 分钟观察（时长来自步骤 ui_options.intervalMinutes，默认 15）。 */
	fun postObserve(bagId: String, operator: LoginUser, req: BloodExecRequest): BloodExecResultVo =
		tourSteps.postObserve(bagId, operator, req)

	fun recycle(bagId: String, operator: LoginUser, req: BloodExecRequest): BloodExecResultVo =
		scanSteps.recycle(bagId, operator, req)

	/** 文书归档联动：事务外完成 ACK，本地事件与业务推进由归档短事务统一提交。 */
	fun prepareLinkedSheetStep(
		bagId: String,
		action: String,
		operator: LoginUser,
		recordId: String,
		sheetCode: String,
		details: Map<String, SheetFillCell>,
		score: BigDecimal,
		proofs: List<BedsideProof> = emptyList(),
		remark: String? = null,
		/** 归档文书所属就诊；与血袋不一致直接拒绝，防止把 A 患者文书挂到 B 患者血袋。 */
		expectedCureNo: String? = null,
	): PreparedBloodStep {
		val bag = support.requireBag(bagId, operator)
		val expected = expectedCureNo?.trim().orEmpty()
		if (expected.isNotEmpty() && !bag.cureNo.equals(expected, ignoreCase = true)) {
			throw BizException.badRequest("文书就诊与血袋就诊不一致，不能联动")
		}
		val step = flow.stepByAction(BloodFlowConfigService.CATEGORY, bag.flowVersion, action.trim().uppercase())
			?: throw BizException.badRequest("输血流程未启用动作：${action.trim().uppercase()}")
		if (!step.stepType.equals("RECORD", ignoreCase = true)) {
			throw BizException.badRequest("该输血动作不是文书步骤，不能随文书归档")
		}
		return recordSteps.prepareLinkedSheetStep(
			bag, step, operator, recordId, sheetCode, details, score, proofs, remark,
		)
	}

	fun toBagVo(row: BloodBagJdbcRepository.BagRow): BloodBagVo = voMapper.toBagVo(row)

	fun toVo(row: TransfusionJdbcRepository.TransfusionRow): TransfusionVo = voMapper.toVo(row)
}