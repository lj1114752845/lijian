package com.ljq.nursing.modules.care.application.action

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exec.TaskExecSpec
import com.ljq.nursing.modules.bedside.application.BedsideFlowConfigService
import com.ljq.nursing.modules.bedside.application.BedsideSourceTypes
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.care.application.CareEventContext
import com.ljq.nursing.modules.care.application.CareMeasureExecTypes
import com.ljq.nursing.modules.care.application.CareRiskTagAction
import com.ljq.nursing.modules.care.application.CareTplItemDef
import com.ljq.nursing.modules.his.application.HisTaskPayloadKeys
import com.ljq.nursing.modules.nursetask.application.NurseTaskSourceTypes
import com.ljq.nursing.modules.nursetask.application.NurseTaskTypes
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository
import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * 护理措施任务动作：文书任务 / 皮试结果推进 / 非巡视措施执行。
 * 原 CareRuleEngine.createSheetTask/createSkinResultTask/executeNonPatrolMeasure/
 * executeRiskMeasure/executeSheetMeasure/resolveBedsideSkinWork，行为不变；
 * 运行于引擎 dispatch 的 REQUIRES_NEW 事务内。
 */
@Component
class CareTaskAction(
	private val tasks: NurseTaskJdbcRepository,
	private val bedsideWorks: BedsideWorkJdbcRepository,
	private val bedsideFlow: BedsideFlowConfigService,
	private val sheets: SheetJdbcRepository,
	private val sysConfig: SysConfigService,
	private val realtime: RealtimePublisher,
	private val objectMapper: ObjectMapper,
	private val riskTagAction: RiskTagAction,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	fun executeNonPatrolMeasure(item: CareTplItemDef, ctx: CareEventContext, actor: AuditActor): Boolean {
		return when (item.execType) {
			CareMeasureExecTypes.RISK_TAG -> {
				executeRiskMeasure(item, ctx, actor)
				val op = if ((item.execAction ?: "set").equals("clear", ignoreCase = true)) "RISK_CLEAR" else "RISK_SET"
				realtime.patientChanged(ctx.cureNo, op = op)
				false
			}
			CareMeasureExecTypes.SHEET -> executeSheetMeasure(item, ctx, actor, copyPayload = true) != null
			else -> false
		}
	}

	fun executeRiskMeasure(item: CareTplItemDef, ctx: CareEventContext, actor: AuditActor) {
		val code = item.execRef?.trim().orEmpty()
		if (code.isBlank()) {
			log.warn("风险标措施缺少 execRef item={}", item.itemCode)
			return
		}
		riskTagAction.applyRisk(
			CareRiskTagAction(
				code = code,
				action = item.execAction?.trim()?.ifBlank { null } ?: "set",
			),
			ctx,
			actor,
		)
	}

	/**
	 * 文书类措施：普通 sheet 任务，或 exec_action=his_skin_result 的皮试结果任务。
	 * 文书码取 exec_ref；皮试未填时回落系统配置 TASK.his_skin_result.sheetCode（默认 SKIN_TEST）。
	 */
	fun executeSheetMeasure(
		item: CareTplItemDef,
		ctx: CareEventContext,
		actor: AuditActor,
		copyPayload: Boolean,
	): String? {
		val action = item.execAction?.trim()?.lowercase().orEmpty()
		val isSkinResult = action == NurseTaskTypes.HIS_SKIN_RESULT
		return if (isSkinResult) {
			createSkinResultTask(item, ctx, actor, copyPayload)
		} else {
			val sheetCode = item.execRef?.trim().orEmpty()
			if (sheetCode.isBlank()) {
				log.warn("文书措施缺少 execRef item={}", item.itemCode)
				return null
			}
			createSheetTask(sheetCode, item.itemName, ctx, actor, copyPayload)
		}
	}

	/**
	 * 皮试结果措施（execAction=his_skin_result）：推进床旁 SKIN 到「挂文书 / SKIN_TEST 出站」步骤，不建护理任务。
	 * 步骤码取流程配置，不写死 RESULT；主路径仍是床旁步骤执行，此处留给 applyTpl 兜底。
	 */
	private fun createSkinResultTask(
		item: CareTplItemDef,
		ctx: CareEventContext,
		actor: AuditActor,
		copyPayload: Boolean,
	): String? {
		val configured = TaskExecSpec.sheetCodeOf(
			sysConfig.getString(SysConfigGroups.TASK, NurseTaskTypes.HIS_SKIN_RESULT, "").ifBlank { null },
			"SKIN_TEST",
		)
		val sheetCode = item.execRef?.trim()?.ifBlank { null } ?: configured
		val work = resolveBedsideSkinWork(ctx)
		if (work == null) {
			log.warn(
				"皮试结果措施：未找到床旁 SKIN 作业 taskId={} sourceRef={} item={}",
				ctx.taskId,
				ctx.taskSourceRefId,
				item.itemCode,
			)
			return null
		}
		val resultStep = resolveSkinSheetStep(work, sheetCode)
		val phase = resultStep?.action?.trim()?.uppercase().orEmpty()
			.ifEmpty { work.currentAction?.trim()?.uppercase().orEmpty() }
		val resolvedSheet = resultStep?.let { bedsideFlow.sheetCode(it) } ?: sheetCode
		val basePayload = CarePayloads.mergePayload(
			objectMapper,
			ctx.payloadJson ?: work.payload,
			ctx.taskId,
			copyPayload,
			CarePayloads.taskPayloadFilter(ctx.source),
		)
		val payload = basePayload.apply {
			if (phase.isNotEmpty()) put(HisTaskPayloadKeys.SKIN_PHASE, phase)
			put("sheetCode", resolvedSheet)
			put("parentTaskId", ctx.taskId.orEmpty())
		}.toString()
		val n = bedsideWorks.updatePayload(work.id, payload, actor)
		if (n == 0) return null
		if (resultStep != null &&
			!resultStep.action.equals(work.currentAction, ignoreCase = true)
		) {
			bedsideWorks.advanceStep(work.id, work.currentAction, resultStep.action, actor)
		}
		return work.id
	}

	/** 皮试文书步：优先匹配 sheetCode，其次按配置的结果步标记（ui_options.resultStep）定位。 */
	private fun resolveSkinSheetStep(work: BedsideWorkRow, sheetCode: String): BedsideFlowStepRow? {
		val steps = bedsideFlow.linearSteps(work.category, work.flowVersion)
		val bySheet = steps.firstOrNull { step ->
			bedsideFlow.sheetCode(step)?.equals(sheetCode, ignoreCase = true) == true
		}
		if (bySheet != null) return bySheet
		return steps.firstOrNull { step -> bedsideFlow.isResultStep(step) }
	}

	/** 床旁皮试作业：优先按作业 id，再按 HIS_EXEC + execPlanId。 */
	private fun resolveBedsideSkinWork(ctx: CareEventContext): BedsideWorkRow? {
		val byId = listOfNotNull(ctx.taskId, ctx.eventId)
			.map { it.trim() }
			.filter { it.isNotEmpty() }
			.distinct()
			.firstNotNullOfOrNull { id ->
				bedsideWorks.findById(id)?.takeIf { it.category.equals("SKIN", ignoreCase = true) }
			}
		if (byId != null) return byId
		val planId = ctx.taskSourceRefId?.trim().orEmpty()
			.ifBlank {
				CarePayloads.payloadText(objectMapper, ctx.payloadJson, HisTaskPayloadKeys.EXEC_PLAN_ID).orEmpty()
			}
			.trim()
		if (planId.isEmpty()) return null
		return bedsideWorks.findBySource(BedsideSourceTypes.HIS_EXEC, planId)
			?.takeIf { it.category.equals("SKIN", ignoreCase = true) }
	}

	private fun createSheetTask(
		sheetCode: String,
		titleHint: String,
		ctx: CareEventContext,
		actor: AuditActor,
		copyPayload: Boolean,
	): String? {
		val parentRef = ctx.taskSourceRefId?.trim().orEmpty()
			.ifBlank { ctx.taskId.orEmpty() }
			.ifBlank { ctx.recordId.trim() }
			.ifBlank { ctx.eventId.trim() }
		if (parentRef.isBlank()) {
			log.warn("文书任务缺少 taskSourceRefId / taskId / recordId / eventId sheet={}", sheetCode)
			return null
		}
		val basePayload = CarePayloads.mergePayload(
			objectMapper,
			ctx.payloadJson,
			ctx.taskId,
			copyPayload,
			CarePayloads.taskPayloadFilter(ctx.source),
		)
		val now = Instant.now()
		val ref = "$parentRef:$sheetCode"
		val sheetName = CarePayloads.resolveSheetName(sheets, sheetCode)
		val title = titleHint.trim().ifBlank {
			if (sheetName != null) "填写《$sheetName》" else "填写文书"
		}.take(200)
		val content = if (sheetName != null) {
			"请填写文书《$sheetName》"
		} else {
			"请填写文书"
		}
		val payload = (basePayload.deepCopy() as ObjectNode).apply {
			put("sheetCode", sheetCode)
			put("parentTaskId", ctx.taskId.orEmpty())
		}.toString()
		return when (
			tasks.upsertExternal(
				NurseTaskJdbcRepository.ExternalTaskInsert(
					taskType = NurseTaskTypes.SHEET,
					title = title,
					content = content,
					usageText = null,
					freq = null,
					patientId = ctx.patientId,
					visitId = ctx.visitId,
					cureNo = ctx.cureNo,
					planTime = now,
					dueTime = now.plus(4, ChronoUnit.HOURS),
					sourceType = NurseTaskSourceTypes.SHEET,
					sourceRefId = ref,
					sourceEvent = ctx.eventType,
					sheetCode = sheetCode,
					payload = payload,
				),
				actor,
			)
		) {
			NurseTaskJdbcRepository.UpsertResult.CREATED,
			NurseTaskJdbcRepository.UpsertResult.UPDATED,
			-> tasks.findBySource(NurseTaskSourceTypes.SHEET, ref)?.id
			NurseTaskJdbcRepository.UpsertResult.SKIPPED -> null
		}
	}
}