package com.ljq.nursing.modules.transfusion.application.exec

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.application.BedsideProof
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.sheet.application.SheetFillCell
import com.ljq.nursing.modules.sheet.application.extract.SheetExtractContext
import com.ljq.nursing.modules.sheet.application.extract.SheetExtractService
import com.ljq.nursing.modules.transfusion.application.BloodBagStatuses
import com.ljq.nursing.modules.transfusion.application.BloodEventCodes
import com.ljq.nursing.modules.transfusion.application.BloodEventService
import com.ljq.nursing.modules.transfusion.application.BloodFlowConfigService
import com.ljq.nursing.modules.transfusion.application.TransfusionCheckService
import com.ljq.nursing.modules.transfusion.infra.BloodBagJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodFlowStepJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.TransfusionJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import java.math.BigDecimal

/**
 * 输血执行 RECORD 类步骤与独立入口：只通过文书归档联动完成，ACK/LOCAL 事件、抽数快照、
 * 反应标记与流程推进由归档方在同一短事务提交。
 */
@Service
class RecordStepExecutor(
	private val transfusions: TransfusionJdbcRepository,
	private val bags: BloodBagJdbcRepository,
	private val flow: BloodFlowConfigService,
	private val events: BloodEventService,
	private val checkService: TransfusionCheckService,
	private val realtime: RealtimePublisher,
	private val sheetExtract: SheetExtractService,
	private val mapper: ObjectMapper,
	private val support: BloodStepSupport,
) {

	/** 文书动作只能随文书归档提交；直接调用会在 HIS ACK 前归档最终文书。 */
	fun completeRecordStep(
		bag: BloodBagJdbcRepository.BagRow,
		step: BloodFlowStepJdbcRepository.StepRow,
	): Nothing {
		support.assertBagExecutable(bag)
		val action = step.action.trim().uppercase()
		if (action == BloodEventCodes.RECORD && !BloodBagStatuses.canRecord(bag)) {
			throw BizException.conflict("仅结束后的血袋可填写输血记录：${support.stateText(bag)}")
		}
		throw BizException.badRequest("文书动作须通过文书归档提交，由归档联动完成 HIS 确认")
	}

	/** 文书提交联动：用本次待归档明细抽数并先取得 ACK，落库动作交给归档短事务。 */
	fun prepareLinkedSheetStep(
		bag: BloodBagJdbcRepository.BagRow,
		step: BloodFlowStepJdbcRepository.StepRow,
		operator: LoginUser,
		recordId: String,
		sheetCode: String,
		details: Map<String, SheetFillCell>,
		score: BigDecimal,
		proofs: List<BedsideProof>,
		remark: String?,
	): PreparedBloodStep {
		val action = step.action.trim().uppercase()
		val reaction = action == BloodEventCodes.REACTION
		if (step.isEntry) {
			support.assertEntryStage(step, bag)
		} else {
			support.assertBagExecutable(bag)
			support.assertCurrentAction(bag, action)
			if (action == BloodEventCodes.RECORD && !BloodBagStatuses.canRecord(bag)) {
				throw BizException.conflict("仅结束后的血袋可填写输血记录：${support.stateText(bag)}")
			}
		}
		if (reaction && (bag.status == BloodBagStatuses.CANCELLED || bag.transfusionReactionFlag != 0)) {
			throw BizException.conflict("血袋已取消或已报告输血反应，不能重复提交")
		}
		if (reaction && events.findByBagAndAction(bag.id, action) != null) {
			throw BizException.conflict("输血反应已提交，不能重复回写或归档")
		}
		val stepSheet = flow.sheetCode(step)?.trim()?.takeIf { it.isNotEmpty() }
			?: throw BizException.badRequest("输血文书步骤未配置 sheetCode")
		if (!stepSheet.equals(sheetCode.trim(), ignoreCase = true)) {
			throw BizException.badRequest("文书类型与当前输血步骤不匹配")
		}
		val verifier = if (step.isEntry) null else {
			checkService.assertStepSecondCheck(bag, step, operator, proofs)
		}
		val otherEmpNo = support.proofValue(proofs, "staff.empNo")
			?: support.proofValue(proofs, "task.staffEmpNo")
		val payload = linkedMapOf<String, Any?>("recordId" to recordId, "sheetCode" to stepSheet)
		if (reaction) {
			payload["reactionFlag"] = true
			payload["sheet"] = details.mapValues { it.value.value }
		}
		val extracted = extractFromCells(step, recordId, stepSheet, bag.cureNo, score, details)
		extracted?.let {
			payload["extract"] = it
			it.forEach { (k, v) -> if (v != null) payload.putIfAbsent(k, v) }
		}
		val actor = AuditActor.of(operator)
		val localOnly = reaction && bag.status == BloodBagStatuses.VOIDED
		val pushed = if (localOnly) null else events.pushConfigured(
			bag = bag,
			step = step,
			actor = actor,
			otherEmpNo = otherEmpNo,
			otherName = verifier,
			payload = payload,
			remark = remark,
		)
		val next = if (step.isEntry) null else {
			flow.nextPhase(BloodFlowConfigService.CATEGORY, bag.flowVersion, step.action)?.action
		}
		val apply = {
			if (localOnly) {
				events.recordLocal(
					bag = bag,
					action = step.action,
					actionName = step.actionName,
					actor = actor,
					payload = payload,
					otherEmpNo = otherEmpNo,
					remark = remark,
				)
			} else {
				events.recordConfigured(
					bag = bag,
					step = step,
					actor = actor,
					pushed = pushed,
					otherEmpNo = otherEmpNo,
					otherName = verifier,
					payload = payload,
					remark = remark,
				)
			}
			applyExtractToLocal(bag, action, extracted, actor, markReaction = !reaction)
			if (reaction) {
				if (transfusions.markReaction(bag.transfusionId, actor) == 0) {
					throw BizException.conflict("输血病例状态已变化，请刷新后重试")
				}
			} else if (!step.isEntry) {
				if (bags.advanceAction(bag.id, step.action, next, actor) == 0) {
					throw BizException.conflict("血袋状态已变化，请刷新后重试")
				}
				if (next == null) support.completeCaseIfIdle(bag, operator)
			}
		}
		val publish = {
			realtime.taskChanged(bag.cureNo, op = "BLOOD_$action", taskId = bag.id, wardCode = bag.wardCode)
		}
		return PreparedBloodStep(apply, publish)
	}

	/** 独立入口文书动作只能随文书归档提交；直接调用无法保证 ACK-first。 */
	fun completeEntryStep(
		bag: BloodBagJdbcRepository.BagRow,
		step: BloodFlowStepJdbcRepository.StepRow,
	): Nothing {
		support.assertEntryStage(step, bag)
		throw BizException.badRequest("文书入口须通过文书归档提交，由归档联动完成 HIS 确认")
	}

	private fun extractFromCells(
		step: BloodFlowStepJdbcRepository.StepRow,
		recordId: String,
		sheetCode: String,
		cureNo: String,
		score: BigDecimal,
		details: Map<String, SheetFillCell>,
	): Map<String, String?>? {
		val expr = flow.extractJsonata(step) ?: return null
		val ctx = SheetExtractContext.fromFillCells(
			sheetCode = sheetCode,
			recordId = recordId,
			cureNo = cureNo,
			score = score.toPlainString(),
			details = details,
		)
		return sheetExtract.extractByExpression(expr, ctx, step.actionName)
	}

	/** 仅写入本地快照；由调用方的本地短事务包裹，不自行开启事务。 */
	private fun applyExtractToLocal(
		bag: BloodBagJdbcRepository.BagRow,
		action: String,
		extracted: Map<String, String?>?,
		actor: AuditActor,
		markReaction: Boolean = true,
	) {
		if (extracted.isNullOrEmpty()) return
		val reaction = extracted.entries.firstOrNull { (k, _) ->
			k.equals("reactionFlag", ignoreCase = true) || k.equals("reaction_flag", ignoreCase = true)
		}?.value
		if (markReaction && isTruthy(reaction) && transfusions.markReaction(bag.transfusionId, actor) == 0) {
			throw BizException.conflict("输血病例状态已变化，请刷新后重试")
		}
		val merged = mergeExtJson(bag.extJson, action, extracted)
		if (bags.updateExtJson(bag.id, merged, actor) == 0) {
			throw BizException.conflict("血袋状态已变化，请刷新后重试")
		}
	}

	private fun isTruthy(value: String?): Boolean {
		val t = value?.trim()?.uppercase().orEmpty()
		return t in setOf("1", "Y", "YES", "TRUE", "是", "有", "POS", "POSITIVE")
	}

	/** 把本动作抽数并入血袋 ext_json（键=动态 action），保留历史其它键。 */
	private fun mergeExtJson(current: String?, key: String, value: Map<String, String?>): String {
		val root: MutableMap<String, Any?> = if (current.isNullOrBlank()) {
			linkedMapOf()
		} else {
			try {
				val parsed: Map<String, Any?> =
					mapper.readValue(current, object : TypeReference<Map<String, Any?>>() {})
				parsed.toMutableMap()
			} catch (_: Exception) {
				linkedMapOf()
			}
		}
		root[key] = value
		return mapper.writeValueAsString(root)
	}
}

/** 已取得 ACK 的输血文书动作；本地落库必须并入文书归档短事务。 */
class PreparedBloodStep internal constructor(
	private val apply: () -> Unit,
	private val publish: () -> Unit,
) {
	fun applyInTx() = apply()

	fun publishChanged() = publish()
}
