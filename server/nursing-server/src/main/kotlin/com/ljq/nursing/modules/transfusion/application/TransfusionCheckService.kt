package com.ljq.nursing.modules.transfusion.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exec.PcTaskCompleteGuard
import com.ljq.nursing.common.exec.TaskExecSpec
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.bedside.application.BedsideProof
import com.ljq.nursing.modules.bedside.application.BedsideWorkScope
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.transfusion.api.dto.BloodCheckCompleteRequest
import com.ljq.nursing.modules.transfusion.api.dto.BloodCheckVo
import com.ljq.nursing.modules.transfusion.api.dto.BloodExecRequest
import com.ljq.nursing.modules.transfusion.api.dto.BloodExecResultVo
import com.ljq.nursing.modules.transfusion.api.dto.BloodVerifierCandidateVo
import com.ljq.nursing.modules.transfusion.infra.BloodBagJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodCheckJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodFlowStepJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.TransfusionJdbcRepository
import com.ljq.nursing.modules.user.infra.UserJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate

/**
 * 输血核对：
 * - ISSUE：护士站核收，按 RECEIVE 配置先取得 HIS ACK，再与核对/血袋推进同事务落库；
 * - BEDSIDE：床旁双人核对，作为 START 的闸门，不单独出站。
 */
@Service
class TransfusionCheckService(
	private val checks: BloodCheckJdbcRepository,
	private val bags: BloodBagJdbcRepository,
	private val transfusions: TransfusionJdbcRepository,
	private val flow: BloodFlowConfigService,
	private val events: BloodEventService,
	private val scope: BedsideWorkScope,
	private val users: UserJdbcRepository,
	private val realtime: RealtimePublisher,
	private val guard: PcTaskCompleteGuard,
	private val mapper: ObjectMapper,
	transactionManager: PlatformTransactionManager,
) {
	private val tx = TransactionTemplate(transactionManager)

	fun listByWard(user: LoginUser, wardCode: String, status: Int?, checkType: String?): List<BloodCheckVo> {
		val ward = wardCode.trim()
		if (ward.isEmpty()) throw BizException.badRequest("病区不能为空")
		scope.assertWardInScope(user, ward)
		val type = checkType?.trim()?.takeIf { it.isNotEmpty() }?.let {
			BloodCheckTypes.normalize(it) ?: throw BizException.badRequest("核对类型仅支持 ISSUE / BEDSIDE")
		}
		return checks.listByWard(scope.wardKeys(ward), status, type).map { toVo(it) }
	}

	fun listByCure(user: LoginUser, cureNo: String, status: Int?, checkType: String?): List<BloodCheckVo> {
		val cure = cureNo.trim()
		if (cure.isEmpty()) throw BizException.badRequest("诊疗号不能为空")
		scope.assertCureInScope(user, cure)
		val type = checkType?.trim()?.takeIf { it.isNotEmpty() }?.let {
			BloodCheckTypes.normalize(it) ?: throw BizException.badRequest("核对类型仅支持 ISSUE / BEDSIDE")
		}
		return checks.listByCure(cure, status, type).map { toVo(it) }
	}

	fun complete(id: String, operator: LoginUser, req: BloodCheckCompleteRequest): BloodCheckVo {
		guard.assertWebMayComplete()
		val row = checks.findById(id.trim()) ?: throw BizException.badRequest("输血核对不存在")
		scope.assertCureInScope(operator, row.cureNo)
		if (!BloodCheckStatuses.canComplete(row.status)) {
			throw BizException.conflict("核对状态不可完成：${WorkStatus.displayName(row.status)}")
		}
		val bag = bags.findById(row.bagId) ?: throw BizException.badRequest("血袋不存在")
		when (row.checkType) {
			BloodCheckTypes.ISSUE -> completeIssue(row, bag, operator, req)
			BloodCheckTypes.BEDSIDE -> completeBedsideRow(row, bag, operator, req)
			else -> throw BizException.badRequest("不支持的输血核对类型")
		}
		return toVo(checks.findById(row.id) ?: row)
	}

	/** 主链核血：确保 ISSUE 核对存在并完成，复用批量核对的同一套校验/回写。 */
	fun completeReceipt(
		bag: BloodBagJdbcRepository.BagRow,
		operator: LoginUser,
		req: BloodExecRequest,
	): BloodExecResultVo {
		guard.assertWebMayComplete()
		scope.assertCureInScope(operator, bag.cureNo)
		if (!BloodBagStatuses.canReceive(bag)) {
			throw BizException.conflict("仅已发血的血袋可核收，当前：${BloodBagStatuses.stateText(bag.status, bag.stage)}")
		}
		if (flow.stepByAction(BloodFlowConfigService.CATEGORY, bag.flowVersion, BloodEventCodes.RECEIVE) == null) {
			throw BizException.badRequest("未启用血袋核收")
		}
		val existing = checks.findByBagAndType(bag.id, BloodCheckTypes.ISSUE)
		completeIssue(existing, bag, operator, BloodCheckCompleteRequest(req.proofs, req.remark))
		val after = bags.findById(bag.id) ?: bag
		return BloodExecResultVo(after.id, after.status, after.stage, after.currentAction, completed = after.currentAction == null)
	}

	private fun completeIssue(
		existing: BloodCheckJdbcRepository.CheckRow?,
		bag: BloodBagJdbcRepository.BagRow,
		operator: LoginUser,
		req: BloodCheckCompleteRequest,
	) {
		if (!BloodBagStatuses.canReceive(bag)) {
			throw BizException.conflict("血袋当前为 ${BloodBagStatuses.stateText(bag.status, bag.stage)}，不可再核收")
		}
		val step = flow.stepByAction(BloodFlowConfigService.CATEGORY, bag.flowVersion, BloodEventCodes.RECEIVE)
			?: throw BizException.badRequest("未启用血袋核收")
		if (existing != null && !BloodCheckStatuses.canComplete(existing.status)) {
			throw BizException.conflict("发血核对状态不可完成：${WorkStatus.displayName(existing.status)}")
		}
		val proofs = req.proofs.orEmpty()
		verifyScan(bag, step, proofs, BloodCheckTypes.ISSUE)
		val actor = AuditActor.of(operator)
		val proofJson = mapper.writeValueAsString(proofs.map { mapOf("expect" to it.expect, "value" to it.value) })
		val payload = mapOf(
			"checkId" to existing?.id,
			"barcode" to (existing?.barcode ?: bag.bagNo),
			"issueNo" to bag.issueNo,
			"requestNo" to bag.requestNo,
			"result" to "PASS",
			"checkBy" to operator.empNo,
			"checkName" to operator.name,
			"checkTime" to actor.at.toString(),
		)
		// HIS 调用在本地事务外；失败时连 ISSUE 核对都不创建，本地零推进。
		val pushed = events.pushConfigured(
			bag = bag,
			step = step,
			actor = actor,
			payload = payload,
			remark = req.remark,
		)
		tx.executeWithoutResult {
			val row = existing ?: checks.upsertIssue(issueInsert(bag, actor), actor)
				.let { (id, _) -> checks.findById(id) ?: error("发血核对落库失败") }
			events.recordConfigured(
				bag = bag,
				step = step,
				actor = actor,
				pushed = pushed,
				payload = payload,
				remark = req.remark,
			)
			val n = checks.markDone(
				id = row.id,
				actor = actor,
				checkBy = operator.empNo,
				checkName = operator.name,
				otherBy = null,
				otherName = null,
				proofJson = proofJson,
				remark = req.remark,
			)
			if (n == 0) throw BizException.conflict("核对状态已变化")
			// 核血在主链：完成后进入下一个主链动作（前评估或开始）。
			val next = flow.nextPhase(BloodFlowConfigService.CATEGORY, bag.flowVersion, BloodEventCodes.RECEIVE)?.action
			if (bags.markReceived(bag.id, actor.at, next, actor) == 0) {
				throw BizException.conflict("血袋状态已变化，请刷新后重试")
			}
			// 多袋病例：所有袋都核收后，病例才进入已核收。
			if (bags.countByCaseStage(bag.transfusionId, BloodBagStatuses.STAGE_ISSUED) == 0) {
				transfusions.markReceived(bag.transfusionId, actor)
			}
		}
		realtime.taskChanged(
			bag.cureNo,
			op = "BLOOD_RECEIVE_COMPLETE",
			taskId = existing?.id ?: bag.id,
			wardCode = bag.wardCode,
		)
	}

	private fun issueInsert(
		bag: BloodBagJdbcRepository.BagRow,
		actor: AuditActor,
	): BloodCheckJdbcRepository.Insert =
		BloodCheckJdbcRepository.Insert(
			transfusionId = bag.transfusionId,
			bagId = bag.id,
			checkType = BloodCheckTypes.ISSUE,
			cureNo = bag.cureNo,
			patientId = bag.patientId,
			visitId = bag.visitId,
			wardCode = bag.wardCode,
			title = "发血 · ${bag.productName.take(160)}",
			barcode = bag.bagNo,
			issueNo = bag.issueNo,
			planTime = actor.at,
		)

	private fun completeBedsideRow(
		row: BloodCheckJdbcRepository.CheckRow,
		bag: BloodBagJdbcRepository.BagRow,
		operator: LoginUser,
		req: BloodCheckCompleteRequest,
	) {
		val step = flow.phaseStep(BloodFlowConfigService.CATEGORY, bag.flowVersion, BloodEventCodes.START)
		val proofs = req.proofs.orEmpty()
		verifyScan(bag, step, proofs, BloodCheckTypes.BEDSIDE)
		val otherNo = proofValue(proofs, "staff.empNo") ?: proofValue(proofs, "task.staffEmpNo")
		assertDualVerifier(operator, bag, otherNo)
		val actor = AuditActor.of(operator)
		val proofJson = mapper.writeValueAsString(proofs.map { mapOf("expect" to it.expect, "value" to it.value) })
		tx.executeWithoutResult {
			val n = checks.markDone(
				id = row.id,
				actor = actor,
				checkBy = operator.empNo,
				checkName = operator.name,
				otherBy = otherNo,
				otherName = otherNo?.let { users.findByEmpNo(it)?.name },
				proofJson = proofJson,
				remark = req.remark,
			)
			if (n == 0) throw BizException.conflict("核对状态已变化")
		}
		realtime.taskChanged(row.cureNo, op = "BLOOD_BEDSIDE_CHECK", taskId = row.id, wardCode = row.wardCode)
	}

	/**
	 * 发血入站按 RECEIVE 动作是否启用生成 ISSUE 核对。
	 * 床旁核对可由本方法单独完成，也可在 START 取得 ACK 后由执行器调用 [completeBedsideAfterAck]。
	 */
	fun createBedside(bagId: String, operator: LoginUser, req: BloodCheckCompleteRequest): BloodCheckVo {
		guard.assertWebMayComplete()
		val bag = bags.findById(bagId.trim()) ?: throw BizException.badRequest("血袋不存在")
		scope.assertCureInScope(operator, bag.cureNo)
		if (!bag.pending || bag.startedAt != null) {
			throw BizException.conflict("仅已发血/已核收的血袋可做床旁核对，当前：${BloodBagStatuses.stateText(bag.status, bag.stage)}")
		}
		checks.findByBagAndType(bag.id, BloodCheckTypes.BEDSIDE)?.takeIf {
			BloodCheckStatuses.isDone(it.status)
		}?.let { return toVo(it) }
		val step = flow.phaseStep(BloodFlowConfigService.CATEGORY, bag.flowVersion, BloodEventCodes.START)
		val proofs = req.proofs.orEmpty()
		verifyScan(bag, step, proofs, BloodCheckTypes.BEDSIDE)
		val otherNo = proofValue(proofs, "staff.empNo") ?: proofValue(proofs, "task.staffEmpNo")
		assertDualVerifier(operator, bag, otherNo)
		val actor = AuditActor.of(operator)
		val proofJson = proofsJson(proofs)
		val id = tx.execute {
			persistBedside(bag, operator, req, otherNo, proofJson, actor)
		} ?: error("床旁核对落库失败")
		realtime.taskChanged(bag.cureNo, op = "BLOOD_BEDSIDE_CHECK", taskId = id, wardCode = bag.wardCode)
		return toVo(checks.findById(id) ?: error("床旁核对落库失败"))
	}

	/**
	 * START 已在事务外完成扫码/双核校验并取得 ACK 后调用。
	 * 本方法只写本地核对，不开启事务、不远程调用，必须由 START 的短事务包裹。
	 */
	fun completeBedsideAfterAck(
		bag: BloodBagJdbcRepository.BagRow,
		operator: LoginUser,
		req: BloodCheckCompleteRequest,
	) {
		guard.assertWebMayComplete()
		if (!bag.pending || bag.startedAt != null) {
			throw BizException.conflict("仅已发血/已核收的血袋可做床旁核对，当前：${BloodBagStatuses.stateText(bag.status, bag.stage)}")
		}
		val step = flow.phaseStep(BloodFlowConfigService.CATEGORY, bag.flowVersion, BloodEventCodes.START)
		val proofs = req.proofs.orEmpty()
		verifyScan(bag, step, proofs, BloodCheckTypes.BEDSIDE)
		val otherNo = proofValue(proofs, "staff.empNo") ?: proofValue(proofs, "task.staffEmpNo")
		assertDualVerifier(operator, bag, otherNo)
		persistBedside(bag, operator, req, otherNo, proofsJson(proofs), AuditActor.of(operator))
	}

	private fun persistBedside(
		bag: BloodBagJdbcRepository.BagRow,
		operator: LoginUser,
		req: BloodCheckCompleteRequest,
		otherNo: String?,
		proofJson: String,
		actor: AuditActor,
	): String {
		val existing = checks.findByBagAndType(bag.id, BloodCheckTypes.BEDSIDE)
		if (existing != null && BloodCheckStatuses.isDone(existing.status)) return existing.id
		val id = existing?.id ?: checks.insert(
			BloodCheckJdbcRepository.Insert(
				transfusionId = bag.transfusionId,
				bagId = bag.id,
				checkType = BloodCheckTypes.BEDSIDE,
				cureNo = bag.cureNo,
				patientId = bag.patientId,
				visitId = bag.visitId,
				wardCode = bag.wardCode,
				title = "床旁双人核对 · ${bag.productName.take(150)}",
				barcode = bag.bagNo,
				issueNo = bag.issueNo,
				planTime = actor.at,
			),
			actor,
		)
		val n = checks.markDone(
			id = id,
			actor = actor,
			checkBy = operator.empNo,
			checkName = operator.name,
			otherBy = otherNo,
			otherName = otherNo?.let { users.findByEmpNo(it)?.name },
			proofJson = proofJson,
			remark = req.remark,
		)
		if (n == 0) throw BizException.conflict("床旁核对状态已变化")
		return id
	}

	private fun proofsJson(proofs: List<BedsideProof>): String =
		mapper.writeValueAsString(proofs.map { mapOf("expect" to it.expect, "value" to it.value) })

	fun assertBedsideDone(bagId: String) {
		val row = checks.findByBagAndType(bagId, BloodCheckTypes.BEDSIDE)
		if (row == null || !BloodCheckStatuses.isDone(row.status) || row.result != "PASS") {
			throw BizException.badRequest("请先完成床旁双人核对后再开始输注")
		}
	}

	/** 开始输注的扫码 + 双人核对；返回复核人姓名，供事件台账留痕。 */
	fun verifyStartProofs(
		bag: BloodBagJdbcRepository.BagRow,
		operator: LoginUser,
		proofs: List<BedsideProof>,
	): String? {
		val step = flow.phaseStep(BloodFlowConfigService.CATEGORY, bag.flowVersion, BloodEventCodes.START)
		verifyScan(bag, step, proofs, BloodCheckTypes.BEDSIDE)
		val otherNo = proofValue(proofs, "staff.empNo") ?: proofValue(proofs, "task.staffEmpNo")
		return assertDualVerifier(operator, bag, otherNo)
	}

	fun verifyPhaseProofs(
		bag: BloodBagJdbcRepository.BagRow,
		action: String,
		proofs: List<BedsideProof>,
	) {
		val step = flow.stepByAction(BloodFlowConfigService.CATEGORY, bag.flowVersion, action)
		// 复核人项恒由独立双人核对闸门校验，不参与扫码计数（D-02）。
		verifyScan(bag, step, proofs, "STEP")
	}

	fun listVerifierCandidates(user: LoginUser, wardCode: String): List<BloodVerifierCandidateVo> {
		val ward = wardCode.trim()
		if (ward.isEmpty()) throw BizException.badRequest("病区不能为空")
		scope.assertWardInScope(user, ward)
		val me = user.empNo.trim()
		return users.findEnabledByWardCode(ward)
			.asSequence()
			.filter { !it.empNo.equals(me, ignoreCase = true) }
			.map { BloodVerifierCandidateVo(empNo = it.empNo, name = it.name) }
			.sortedBy { it.name }
			.toList()
	}

	fun toVo(row: BloodCheckJdbcRepository.CheckRow): BloodCheckVo =
		BloodCheckVo(
			id = row.id,
			transfusionId = row.transfusionId,
			bagId = row.bagId,
			checkType = row.checkType,
			status = row.status,
			cureNo = row.cureNo,
			patientId = row.patientId,
			visitId = row.visitId,
			wardCode = row.wardCode,
			title = row.title,
			barcode = row.barcode,
			issueNo = row.issueNo,
			checkBy = row.checkBy,
			checkName = row.checkName,
			otherBy = row.otherBy,
			otherName = row.otherName,
			checkTime = row.checkTime,
			result = row.result,
			remark = row.remark,
			beforeComplete = scanSteps(row, bags.findById(row.bagId)),
			planTime = row.planTime,
			dueTime = row.dueTime,
			endedAt = row.endedAt,
		)

	private fun scanSteps(row: BloodCheckJdbcRepository.CheckRow, bag: BloodBagJdbcRepository.BagRow?): List<Map<String, Any?>> {
		if (bag == null) return emptyList()
		val action = when (row.checkType) {
			BloodCheckTypes.BEDSIDE -> BloodEventCodes.START
			else -> BloodEventCodes.RECEIVE
		}
		val step = flow.stepByAction(BloodFlowConfigService.CATEGORY, bag.flowVersion, action)
		if (step != null) {
			val second = flow.secondCheck(step, defaultWhenAbsent = action == BloodEventCodes.START)
			val steps = flow.parseList(step.scanJson)
				.filterNot { (it["expect"]?.toString() ?: "").startsWith("staff.") }
				.toMutableList()
			if (second) {
				steps += mapOf("op" to "scan", "label" to "复核人工牌", "expect" to "staff.empNo", "scope" to "task")
			}
			return steps
		}
		return emptyList()
	}

	private fun verifyScan(
		bag: BloodBagJdbcRepository.BagRow,
		step: BloodFlowStepJdbcRepository.StepRow?,
		proofs: List<BedsideProof>,
		checkType: String,
	) {
		val rawSteps = if (step != null) flow.parseList(step.scanJson) else emptyList()
		// 复核人（staff.* / task.staffEmpNo）走独立双人核对闸门，不参与扫码计数校验。
		val steps = rawSteps.filter { !(it["expect"]?.toString() ?: "").startsWith("staff.") }
		val scanProofs = proofs.filterNot {
			val e = it.expect.trim()
			e.startsWith("staff.", ignoreCase = true) || e.equals("task.staffEmpNo", ignoreCase = true)
		}
		if (steps.isEmpty()) return
		val values = scope.findPatientValues(bag.cureNo)
		val err = TaskExecSpec.verify(
			steps.map { TaskExecSpec.Step(it["op"]?.toString() ?: "scan", it["label"]?.toString() ?: "", it["expect"]?.toString() ?: "", it["scope"]?.toString() ?: "task") },
			scanProofs.map { TaskExecSpec.Proof(it.expect, it.value) },
		) { expect ->
			when {
				TaskExecSpec.patField(expect) != null ->
					TaskExecSpec.patField(expect)?.let { values[it]?.trim() }
				TaskExecSpec.planField(expect) != null -> bag.bagNo
				expect.equals("staff.empNo", ignoreCase = true) ||
					expect.equals("task.staffEmpNo", ignoreCase = true) ->
					proofValue(proofs, expect)
				else -> null
			}
		}
		if (err != null) throw BizException.badRequest(err)
		if (checkType == BloodCheckTypes.BEDSIDE &&
			rawSteps.any { (it["expect"]?.toString() ?: "").startsWith("staff.") } &&
			(proofValue(proofs, "staff.empNo") ?: proofValue(proofs, "task.staffEmpNo")).isNullOrBlank()
		) {
			throw BizException.badRequest("床旁核对须填写复核人")
		}
	}

	/** 任意动作的双人核对闸门：开启时要求采集「复核人工牌」。 */
	fun assertStepSecondCheck(
		bag: BloodBagJdbcRepository.BagRow,
		step: BloodFlowStepJdbcRepository.StepRow?,
		operator: LoginUser,
		proofs: List<BedsideProof>,
	): String? {
		if (!flow.secondCheck(step)) return null
		val otherNo = proofValue(proofs, "staff.empNo") ?: proofValue(proofs, "task.staffEmpNo")
		return assertDualVerifier(operator, bag, otherNo)
	}

	private fun assertDualVerifier(operator: LoginUser, bag: BloodBagJdbcRepository.BagRow, otherNo: String?): String {
		val second = otherNo?.trim().orEmpty()
		if (second.isEmpty()) throw BizException.badRequest("床旁核对须填写复核人")
		if (second.equals(operator.empNo.trim(), ignoreCase = true)) {
			throw BizException.badRequest("复核人须与操作人不同账号")
		}
		val user = users.findByEmpNo(second) ?: throw BizException.badRequest("复核人工牌无法识别")
		if (user.status != 1) throw BizException.badRequest("复核人账号已停用")
		val ward = bag.wardCode?.trim().orEmpty()
		if (ward.isNotEmpty() && !users.empIntersectsWardCode(second, ward)) {
			throw BizException.badRequest("复核人须为本病区护士")
		}
		return user.name
	}

	private fun proofValue(proofs: List<BedsideProof>, expect: String): String? =
		proofs.firstOrNull { it.expect.equals(expect, ignoreCase = true) }?.value?.trim()?.takeIf { it.isNotEmpty() }
}
