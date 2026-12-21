package com.ljq.nursing.modules.bedside.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.exec.PcTaskCompleteGuard
import com.ljq.nursing.modules.bedside.api.dto.BedsideStepRequest
import com.ljq.nursing.modules.bedside.api.dto.BedsideStepResultVo
import com.ljq.nursing.modules.bedside.infra.BedsideEventJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.his.domain.HisOutboundStatus
import com.ljq.nursing.modules.his.domain.outboundPushResultOrNull
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.sheet.application.SheetFillCell
import com.ljq.nursing.modules.sheet.application.extract.SheetExtractContext
import com.ljq.nursing.modules.sheet.application.extract.SheetExtractService
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.math.BigDecimal

/**
 * 床旁统一步骤执行器：所有作业类型共用一个入口。
 * 顺序：当前步骤校验 → 业务前置 → 双人核对 → 扫码 → 出站拿 ACK → 同一短事务内事件落库+推进指针。
 * 所有真实 HIS 出站均须明确 ACK；失败直接抛错、本地零痕迹，不产生独立重试入口。
 */
@Service
class BedsideStepService(
	private val works: BedsideWorkJdbcRepository,
	private val flow: BedsideFlowConfigService,
	private val sheetExtract: SheetExtractService,
	private val scans: BedsideScanSupport,
	private val secondCheck: BedsideSecondCheckGuard,
	private val events: BedsideEventService,
	private val scope: BedsideWorkScope,
	private val realtime: RealtimePublisher,
	private val guard: PcTaskCompleteGuard,
	private val handlers: List<BedsideStepHandler>,
	transactionManager: PlatformTransactionManager,
) {
	private val tx = TransactionTemplate(transactionManager)

	fun complete(
		workId: String,
		action: String,
		operator: LoginUser,
		req: BedsideStepRequest,
		enforceWebGuard: Boolean = true,
	): BedsideStepResultVo = prepare(workId, action, operator, req, enforceWebGuard).commit()

	/**
	 * 文书归档联动：命中床旁作业时，准备完成**当前待办步骤**（不写死 RESULT）。
	 * 仅当当前步骤配置的 ui_options.sheetCode 与归档文书码一致时推进，避免错步完结。
	 * 出站 ACK 已在事务外完成；调用方把 [PreparedStep.applyInTx] 并入归档短事务，任一失败整链回滚。
	 * 不过 PC 床旁门禁；未命中返回 null，由调用方回退护理任务路径。
	 */
	fun prepareLinkedSheetWork(
		workId: String,
		operator: LoginUser,
		sheetRecordId: String?,
		details: Map<String, SheetFillCell>,
		score: BigDecimal,
		archivedSheetCode: String? = null,
		/** 归档文书所属就诊；与作业患者不一致直接拒绝，防止文书挂错患者。 */
		expectedCureNo: String? = null,
	): PreparedStep? {
		val work = works.findById(workId.trim()) ?: return null
		val expected = expectedCureNo?.trim().orEmpty()
		if (expected.isNotEmpty() && !work.cureNo.equals(expected, ignoreCase = true)) {
			throw BizException.badRequest("文书就诊与床旁作业不一致，不能联动")
		}
		if (!BedsideWorkStatuses.canExecute(work.status)) return null
		val step = flow.resolveCurrent(work) ?: return null
		val stepSheet = flow.sheetCode(step) ?: return null
		val archived = archivedSheetCode?.trim().orEmpty()
		if (archived.isNotEmpty() && !stepSheet.equals(archived, ignoreCase = true)) return null
		scope.assertCureInScope(operator, work.cureNo)
		// 事件留痕归档文书号：移动端/PC 详情靠 payload.recordId 回查已填文书
		val recordId = sheetRecordId?.trim()?.takeIf { it.isNotEmpty() }
		val payload = linkedMapOf<String, Any?>("sheetCode" to stepSheet)
		recordId?.let { payload["recordId"] = it }
		flow.extractJsonata(step)?.let { expression ->
			val context = SheetExtractContext.fromFillCells(
				sheetCode = stepSheet,
				recordId = recordId,
				cureNo = work.cureNo,
				score = score.toPlainString(),
				details = details,
			)
			payload["extract"] = sheetExtract.extractByExpression(expression, context, step.actionName)
		}
		return prepare(
			workId = work.id,
			action = step.action,
			operator = operator,
			req = BedsideStepRequest(sheetRecordId = sheetRecordId, details = details, payload = payload),
			enforceWebGuard = false,
			allowRecord = true,
		)
	}

	/** 校验 + 出站（事务外）；通过后返回待落库动作，本地写入由调用方决定放进哪个短事务。 */
	private fun prepare(
		workId: String,
		action: String,
		operator: LoginUser,
		req: BedsideStepRequest,
		enforceWebGuard: Boolean,
		allowRecord: Boolean = false,
	): PreparedStep {
		if (enforceWebGuard) guard.assertWebMayComplete()
		val work = works.findById(workId.trim()) ?: throw BizException.badRequest("床旁作业不存在")
		scope.assertCureInScope(operator, work.cureNo)
		val code = action.trim().uppercase()
		val step = flow.stepByAction(work.category, work.flowVersion, code)
			?: throw BizException.badRequest("床旁流程未启用步骤：$code")
		if (!allowRecord && BedsideStepTypes.isRecord(step.stepType)) {
			throw BizException.badRequest("文书步骤必须通过文书归档联动完成")
		}
		val entry = step.isEntry
		if (!entry) {
			val current = flow.resolveCurrent(work)
				?: throw BizException.conflict("当前无待执行步骤")
			if (!current.action.equals(code, ignoreCase = true)) {
				throw BizException.conflict("当前待完成步骤为 ${current.action}，不能直接完成 $code")
			}
		}
		val handler = handlerFor(work.category)
		handler.assertCanComplete(work, step, operator)
		// 巡视类步骤按配置时长卡点（ui_options.enforceInterval，缺省强制），与输血同构
		if (!entry && BedsideStepTypes.isTour(step.stepType)) assertIntervalReady(step, work)
		val proofs = req.proofs.orEmpty()
		val otherEmpNo = proofValue(proofs, "staff.empNo") ?: proofValue(proofs, "task.staffEmpNo")
		val requireSecond = !entry && flow.secondCheck(step)
		if (requireSecond) secondCheck.assertDualVerifier(operator, work.wardCode, otherEmpNo)
		if (!entry) scans.verify(work, step, proofs)

		val actor = AuditActor.of(operator)
		val otherName = secondCheck.nameOf(otherEmpNo)
		val publish = {
			realtime.taskChanged(work.cureNo, op = "BEDSIDE_$code", taskId = work.id, wardCode = work.wardCode)
		}
		if (entry) {
			// 独立入口与主链同口径：只看该步骤 his_writeback，ACK 先行。
			val outbound = handler.outbound(work, step, actor, req, null)
			var pushed: Any? = null
			val payload = handler.eventPayload(work, step, req).toMutableMap()
			flow.sheetCode(step)?.let { payload["sheetCode"] = it }
			val event = events.recordAndPush(work, step, actor, otherEmpNo, otherName, payload) {
				outbound?.push().also { pushed = it }
			}
			val publishEntry = {
				publish()
				pushed.outboundPushResultOrNull()?.publishAfterCommit()
				Unit
			}
			return PreparedStep(
				work = work,
				apply = {},
				publish = publishEntry,
				toResult = { result(work, null, event.outboundStatus, completed = false) },
				tx = tx,
			)
		}

		val next = flow.nextAfter(work.category, work.flowVersion, code)?.action
		val outbound = handler.outbound(work, step, actor, req, next)
		val outboundResult = outbound?.push()
		val pushResult = outboundResult.outboundPushResultOrNull()
		if (pushResult != null) HisOutboundStatus.requireAck(pushResult, "床旁执行回写失败")
		val publishAfterCommit = {
			publish()
			if (pushResult != null) pushResult.publishAfterCommit()
			Unit
		}
		val payload = handler.eventPayload(work, step, req)
		var event: BedsideEventJdbcRepository.EventRow? = null
		val recordEvent = {
			events.recordAndPush(work, step, actor, otherEmpNo, otherName, payload) { outboundResult }
		}
		val advance = {
			handler.apply(work, step, operator, req, actor, next, outboundResult)
			// 末步仍保留原指针，完成后在同一状态闸门上原子补终态。
			if (next == null && works.markDone(work.id, work.currentAction, actor) == 0) {
				throw BizException.conflict("作业状态已变化")
			}
		}
		return PreparedStep(
			work = work,
			apply = { event = recordEvent(); advance() },
			publish = publishAfterCommit,
			toResult = {
				val after = works.findById(work.id) ?: work
				result(
					after,
					flow.resolveCurrent(after),
					event?.outboundStatus,
					BedsideWorkStatuses.isDoneLike(after.status),
				)
			},
			tx = tx,
		)
	}

	private fun handlerFor(category: String): BedsideStepHandler =
		handlers.firstOrNull { handler -> handler.categories.any { it.equals(category.trim(), ignoreCase = true) } }
			?: throw BizException.badRequest("暂不支持的床旁作业类别：$category")

	/**
	 * 巡视时长闸门：ui_options.enforceInterval=true（缺省）时，作业开始未满 intervalMinutes 不允许执行；
	 * 关掉后可提前执行（时长仍由 UI 展示）。作业无开始时间时不拦。
	 */
	private fun assertIntervalReady(step: com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow, work: BedsideWorkRow) {
		if (!flow.enforceInterval(step)) return
		val base = work.startedAt ?: return
		val minutes = flow.intervalMinutes(step)
		val readyAt = base.plusSeconds(minutes * 60L)
		val now = java.time.Instant.now()
		if (!now.isBefore(readyAt)) return
		val remain = (java.time.Duration.between(now, readyAt).seconds + 59) / 60
		throw BizException.conflict("${step.actionName}须满 $minutes 分钟，还需约 $remain 分钟")
	}

	private fun result(
		work: BedsideWorkRow,
		step: com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow?,
		outboundStatus: String?,
		completed: Boolean,
	): BedsideStepResultVo {
		val row = works.findById(work.id) ?: work
		val nextAction = step?.action
		val nextActionName = step?.actionName
		return BedsideStepResultVo(
			id = row.id,
			status = row.status,
			currentAction = row.currentAction,
			nextAction = nextAction,
			nextActionName = nextActionName,
			completed = completed,
			outboundStatus = outboundStatus,
		)
	}

	private fun proofValue(proofs: List<BedsideProof>, expect: String): String? =
		proofs.firstOrNull { it.expect.equals(expect, ignoreCase = true) }?.value?.trim()?.takeIf { it.isNotEmpty() }
}

/**
 * 已完成出站并通过强确认闸门的执行步骤：[applyInTx] 只做本地落库（事件行 + 业务推进）。
 * 普通入口 [commit] 自开短事务；文书归档联动把 [applyInTx] 并入归档事务，任一失败整链回滚。
 */
class PreparedStep internal constructor(
	val work: BedsideWorkRow,
	private val apply: () -> Unit,
	private val publish: () -> Unit,
	private val toResult: () -> BedsideStepResultVo,
	private val tx: TransactionTemplate,
) {
	/** 本地落库（须在事务内调用）：事件行 + 业务推进。 */
	fun applyInTx() = apply()

	/** 事务提交后的实时广播（联动场景由归档方在整事务提交后调用）。 */
	fun publishChanged() = publish()

	internal fun commit(): BedsideStepResultVo {
		tx.execute { apply() }
		publish()
		return toResult()
	}
}
