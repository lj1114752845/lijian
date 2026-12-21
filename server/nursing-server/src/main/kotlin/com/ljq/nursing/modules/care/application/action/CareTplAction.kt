package com.ljq.nursing.modules.care.application.action

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.id.TimeOrderedUuid
import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.modules.care.application.CareBeforeComplete
import com.ljq.nursing.modules.care.application.CareEventContext
import com.ljq.nursing.modules.care.application.CareEventTypes
import com.ljq.nursing.modules.care.application.CareExecLimit
import com.ljq.nursing.modules.care.application.CareFlowAction
import com.ljq.nursing.modules.care.application.CareFreq
import com.ljq.nursing.modules.care.application.CareMeasureExecTypes
import com.ljq.nursing.modules.care.application.CareRiskTagAction
import com.ljq.nursing.modules.care.application.CareRiskTagCatalog
import com.ljq.nursing.modules.care.application.CareRuleDef
import com.ljq.nursing.modules.care.application.CareThenAction
import com.ljq.nursing.modules.care.application.CareTplItemDef
import com.ljq.nursing.modules.care.infra.CareOpenEventJdbcRepository
import com.ljq.nursing.modules.care.infra.item.CarePlanItemJdbcRepository
import com.ljq.nursing.modules.care.infra.plan.CarePlanJdbcRepository
import com.ljq.nursing.modules.care.infra.template.CareRuleTemplateJdbcRepository
import com.ljq.nursing.modules.care.application.trigger.TriggerSource
import com.ljq.nursing.modules.nursetask.application.NurseTaskMeta
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import org.springframework.stereotype.Component

/** applyTpl 自动执行结果（原 CareRuleEngine.ApplyTplAutoResult）。 */
data class ApplyTplAutoResult(
	val planId: String?,
	val taskIds: List<String>,
	val taskNotify: Boolean,
	val riskSet: Boolean,
)

/**
 * 护理模板动作：开/停模板、措施筛选与调和。
 * 原 CareRuleEngine.applyTplAuto/openTpl/stopTpl/selectItems/isExplicitItemFilter/
 * stopActiveItemsNotKept；规则 dispatch 使用 REQUIRES_NEW，手动勾选加入调用方事务。
 */
@Component
class CareTplAction(
	private val templates: CareRuleTemplateJdbcRepository,
	private val plans: CarePlanJdbcRepository,
	private val items: CarePlanItemJdbcRepository,
	private val openEvents: CareOpenEventJdbcRepository,
	private val tasks: NurseTaskJdbcRepository,
	private val riskTags: CareRiskTagCatalog,
	private val sysConfig: SysConfigService,
	private val objectMapper: ObjectMapper,
	private val riskTagAction: RiskTagAction,
	private val taskAction: CareTaskAction,
) {
	/** 开模板：默认项立即执行；文书归档的可选措施等护士确认后再激活。 */
	fun applyTplAuto(
		tplCode: String,
		action: CareFlowAction,
		rule: CareRuleDef,
		ctx: CareEventContext,
		actor: AuditActor,
	): ApplyTplAutoResult {
		assertVisitOpen(ctx.cureNo)
		val claim = openEvents.claim(ctx.source.id, CareOpenEventJdbcRepository.Kind.AUTO, ctx.cureNo, tplCode, actor.at)
		if (!claim.created) return ApplyTplAutoResult(claim.row.planId, emptyList(), false, false)
		val scoped = selectItems(templates.listTplItems(tplCode), action.raw["items"])
		val autos = scoped.filter { it.autoExec }
		val taskIds = ArrayList<String>()
		var taskNotify = false
		var riskSet = false
		for (item in autos.filter { it.execType != CareMeasureExecTypes.PATROL }) {
			when (item.execType) {
				CareMeasureExecTypes.RISK_TAG -> {
					taskAction.executeRiskMeasure(item, ctx, actor)
					if ((item.execAction ?: "set").equals("set", ignoreCase = true)) riskSet = true
				}
				CareMeasureExecTypes.SHEET -> {
					val id = taskAction.executeSheetMeasure(item, ctx, actor, action.copyPayload)
					if (id != null) {
						taskIds += id
						taskNotify = true
					}
				}
			}
		}
		val scopedPatrols = scoped.filter { it.execType == CareMeasureExecTypes.PATROL }
		val deferStoppedPatrols = ctx.eventType == CareEventTypes.SHEET_ARCHIVED && scoped.any { !it.autoExec }
		val stoppedCodes = if (deferStoppedPatrols) {
			emptySet()
		} else {
			// 与停用/复评共用计划锁，避免漏开此前已停的可选巡视。
			plans.lockByCureAndTpl(ctx.cureNo, tplCode)
			items.listStoppedItemCodes(ctx.cureNo, tplCode).map { it.uppercase() }.toSet()
		}
		// 归档弹窗未确认前只开默认项，避免旧措施闪现后被勾选结果取消
		val patrols = scopedPatrols.filter { it.autoExec || (!deferStoppedPatrols && it.itemCode.uppercase() in stoppedCodes) }
		var planId: String? = null
		if (patrols.isNotEmpty()) {
			planId = openTpl(
				tplCode = tplCode,
				then = CareThenAction(
					addTpl = tplCode,
					items = patrols.map { it.itemCode },
					reason = action.raw["reason"]?.toString()?.trim()?.ifBlank { null },
				),
				rule = rule,
				ctx = ctx,
				actor = actor,
				preserveActive = ctx.eventType == CareEventTypes.SHEET_ARCHIVED,
			)
			taskNotify = true
		}
		// 归档自动动作只补齐缺失默认项；护士勾选重开由 CareMeasureSelectionService 逐条替换。
		// 其它规则触发仍按显式 items 停用范围外巡视。
		if (ctx.eventType != CareEventTypes.SHEET_ARCHIVED && isExplicitItemFilter(action.raw["items"])) {
			val keep = scopedPatrols.map { it.itemCode.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()
			val allPatrolCodes = templates.listTplItems(tplCode)
				.filter { it.execType == CareMeasureExecTypes.PATROL }
				.map { it.itemCode.trim().uppercase() }
				.filter { it.isNotEmpty() }
				.toSet()
			if (stopActiveItemsNotKept(ctx.cureNo, tplCode, keep, allPatrolCodes, actor)) {
				taskNotify = true
			}
		}
		return ApplyTplAutoResult(planId, taskIds, taskNotify, riskSet)
	}

	fun openTpl(
		tplCode: String,
		then: CareThenAction,
		rule: CareRuleDef,
		ctx: CareEventContext,
		actor: AuditActor,
		freqOverrides: Map<String, String> = emptyMap(),
		limitOverrides: Map<String, Int> = emptyMap(),
		preserveActive: Boolean = false,
	): String {
		assertVisitOpen(ctx.cureNo)
		val tplName = templates.findTplName(tplCode) ?: error("模板不存在或未启用: $tplCode")
		val allItems = templates.listTplItems(tplCode).filter { it.execType == CareMeasureExecTypes.PATROL }
		val selected = selectItems(allItems, then.items).map { item ->
			val code = item.itemCode.trim().uppercase()
			val rawFreq = freqOverrides[code]?.takeIf { it.isNotBlank() } ?: item.freq
			val freq = CareFreq.normalize(rawFreq)
			val rawLimit = limitOverrides[code] ?: item.execLimit
			val limit = if (CareFreq.kind(freq) == CareFreq.Kind.ONCE) null else CareExecLimit.effective(freq, rawLimit) ?: -1
			item.copy(freq = freq, execLimit = limit)
		}
		if (selected.isEmpty()) error("模板无可开巡视措施: $tplCode")
		val opened = selected.mapNotNull { items.findByOpenEvent(ctx.source.id, tplCode, it.itemCode) }
		if (opened.size == selected.size) return opened.first().planId

		val now = actor.at
		val sourceSheet = ctx.source as? TriggerSource.Sheet
		val sourceRecordId = sourceSheet?.recordId?.trim()?.ifBlank { null }
		val sourceRecordTime = sourceSheet?.recordTime
		val sourceSubmitTime = sourceSheet?.submitTime
		val lockedPlan = plans.lockByCureAndTpl(ctx.cureNo, tplCode)
		val planId = when {
			lockedPlan?.status == 1 -> lockedPlan.id
			lockedPlan?.status == 2 -> {
				check(plans.reactivatePlan(lockedPlan.id, actor)) { "复评激活护理计划失败: $tplCode" }
				lockedPlan.id
			}
			lockedPlan != null -> error("护理计划状态不可复评: status=${lockedPlan.status}")
			else -> {
				plans.insertPlanIfAbsent(
					id = TimeOrderedUuid.next(),
					patientId = ctx.patientId,
					visitId = ctx.visitId,
					cureNo = ctx.cureNo,
					wardCode = ctx.wardCode,
					tplCode = tplCode,
					tplName = tplName,
					ruleCode = rule.code,
					reason = then.reason,
					recordId = sourceRecordId,
					sheetCode = ctx.sheetCode,
					actor = actor,
				)
				plans.lockByCureAndTpl(ctx.cureNo, tplCode)?.id
					?: error("开护理计划失败: $tplCode")
			}
		}
		plans.touchPlan(planId, rule.code, then.reason, sourceRecordId, actor)
		val activeByCode = items.listActiveItemsForTpl(ctx.cureNo, tplCode)
			.groupBy { it.itemCode.trim().uppercase() }
		for (item in selected) {
			val code = item.itemCode.trim().uppercase()
			if (items.findByOpenEvent(ctx.source.id, tplCode, item.itemCode) != null) continue
			if (preserveActive && activeByCode[code].orEmpty().isNotEmpty()) continue
			val oldActive = activeByCode[code].orEmpty()
			tasks.cancelPendingByCareItemIds(oldActive.map { it.itemId }, actor)
			oldActive.forEach { check(items.stopItem(it.itemId, actor)) { "停用旧护理措施失败: ${it.itemId}" } }

			val generated = items.countGeneratedTasks(ctx.cureNo, tplCode, item.itemCode)
			val limit = CareExecLimit.effective(item)
			val canGenerate = CareFreq.kind(item.freq) == CareFreq.Kind.ONCE || limit == null || generated < limit
			val interval = CareFreq.intervalMinutes(item.freq)
			val next = if (canGenerate && interval != null && (limit == null || generated + 1 < limit)) {
				now.plusSeconds(interval.toLong() * 60)
			} else null
			val itemId = TimeOrderedUuid.next()
			items.insertItem(
				id = itemId,
				planId = planId,
				item = item,
				ruleCode = rule.code,
				nextPlanTime = next,
				openEventId = ctx.source.id,
				sourceRecordId = sourceRecordId,
				sourceRecordTime = sourceRecordTime,
				sourceSubmitTime = sourceSubmitTime,
				actor = actor,
			)
			if (!canGenerate) continue
			val dueGraceMin = when (CareFreq.kind(item.freq)) {
				CareFreq.Kind.ONCE -> NurseTaskMeta.stDueMinutes(sysConfig)
				CareFreq.Kind.INTERVAL -> interval ?: 0
			}
			tasks.insertFirstCareTask(
				itemId = itemId,
				title = item.itemName,
				freq = item.freq,
				patientId = ctx.patientId,
				visitId = ctx.visitId,
				cureNo = ctx.cureNo,
				ruleCode = rule.code,
				recordId = sourceRecordId,
				sheetCode = ctx.sheetCode,
				dueTime = now.plusSeconds(dueGraceMin.toLong() * 60),
				actor = actor,
				payload = withSurgeryContext(
					CareBeforeComplete.encodeTaskPayload(item.evidenceReqs, item.beforeComplete, objectMapper),
					ctx,
				),
			)
		}
		openEvents.bindPlan(ctx.source.id, CareOpenEventJdbcRepository.Kind.AUTO, tplCode, planId)
		openEvents.bindPlan(ctx.source.id, CareOpenEventJdbcRepository.Kind.SELECT, tplCode, planId)
		return planId
	}

	private fun assertVisitOpen(cureNo: String) {
		val status = plans.lockVisitStatus(cureNo) ?: return
		if (status.equals(VisitStatuses.OUT, ignoreCase = true) ||
			status.equals(VisitStatuses.CANCEL_WARD_IN, ignoreCase = true)
		) {
			throw BizException.conflict("就诊已出院，不能开立护理措施")
		}
	}

	/**
	 * 手术派生护理包（HIS_SURGERY_PRE_OP → PRE_OP_CARE）：把触发 payload 里的
	 * surgeryName/surgeryId 注入首任务 payload，护士在任务行能看出是哪台手术。
	 * 仅手术事件（SURGERY_UPSERT）且带手术名时注入；其它护理包不受影响。
	 * 滚动任务由 NurseTaskRollService 继承同键，全程可见。
	 */
	private fun withSurgeryContext(basePayload: String, ctx: CareEventContext): String {
		if (ctx.hisEventCode != "SURGERY_UPSERT") return basePayload
		val name = ctx.sourcePayload["surgeryName"]?.toString()?.trim().orEmpty()
		if (name.isEmpty()) return basePayload
		return try {
			val root = objectMapper.readTree(basePayload)
			if (!root.isObject) return basePayload
			(root as com.fasterxml.jackson.databind.node.ObjectNode).put("surgeryName", name)
			val sid = ctx.sourcePayload["surgeryId"]?.toString()?.trim().orEmpty()
			if (sid.isNotEmpty()) root.put("surgeryId", sid)
			objectMapper.writeValueAsString(root)
		} catch (_: Exception) {
			basePayload
		}
	}

	/**
	 * 停计划；并按模板内「默认执行且 action=set」的风险标措施清标
	 * （开模板可能只打标未建巡视计划，故无 active plan 时仍清标）。
	 * @return 是否清过至少一枚风险标
	 */
	fun stopTpl(tplCode: String, ctx: CareEventContext, actor: AuditActor): Boolean {
		plans.lockVisitStatus(ctx.cureNo)
		val planId = plans.lockByCureAndTpl(ctx.cureNo, tplCode)
			?.takeIf { it.status == 1 }?.id
		if (planId != null) {
			val itemIds = items.listActiveItemIds(planId)
			tasks.cancelPendingByCareItemIds(itemIds, actor)
			items.stopItemsByPlan(planId, actor)
			plans.stopPlan(planId, actor)
		}
		var cleared = false
		for (item in templates.listTplItems(tplCode)) {
			if (item.execType != CareMeasureExecTypes.RISK_TAG || !item.autoExec) continue
			val act = (item.execAction ?: "set").lowercase()
			if (act != "set") continue
			val code = item.execRef?.trim().orEmpty()
			if (code.isBlank() || riskTags.findEnabled(code) == null) continue
			riskTagAction.applyRisk(CareRiskTagAction(code = riskTags.requireEnabledCode(code), action = "clear"), ctx, actor)
			cleared = true
		}
		return cleared
	}

	fun selectItems(all: List<CareTplItemDef>, items: Any?): List<CareTplItemDef> {
		if (items == null) return all
		if (items is String && (items == "*" || items.isBlank())) return all
		val codes = when (items) {
			is Collection<*> -> items.mapNotNull { it?.toString()?.trim()?.ifBlank { null } }.toSet()
			else -> items.toString().split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
		}
		if (codes.isEmpty() || codes.contains("*")) return all
		val upper = codes.map { it.uppercase() }.toSet()
		return all.filter { it.itemCode.trim().uppercase() in upper }
	}

	/** 规则 then.items 是否为显式清单（非 null / * / 空）。 */
	fun isExplicitItemFilter(items: Any?): Boolean {
		if (items == null) return false
		if (items is String) {
			val s = items.trim()
			return s.isNotEmpty() && s != "*"
		}
		if (items is Collection<*>) {
			val codes = items.mapNotNull { it?.toString()?.trim()?.ifBlank { null } }
			return codes.isNotEmpty() && codes.none { it == "*" }
		}
		val s = items.toString().trim()
		return s.isNotEmpty() && s != "*"
	}

	/**
	 * 停掉本就诊模板下仍生效、且落入 [candidateCodes]、但不在 [keepCodes] 的措施，并取消其待办。
	 * @return 是否停过至少一条
	 */
	fun stopActiveItemsNotKept(
		cureNo: String,
		tplCode: String,
		keepCodes: Set<String>,
		candidateCodes: Set<String>,
		actor: AuditActor,
	): Boolean {
		if (candidateCodes.isEmpty()) return false
		plans.lockVisitStatus(cureNo)
		if (plans.lockByCureAndTpl(cureNo, tplCode)?.status != 1) return false
		val keep = keepCodes.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()
		val candidates = candidateCodes.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()
		val toStop = items.listActiveItemsForTpl(cureNo, tplCode).filter { row ->
			val code = row.itemCode.trim().uppercase()
			code in candidates && code !in keep
		}
		if (toStop.isEmpty()) return false
		tasks.cancelPendingByCareItemIds(toStop.map { it.itemId }, actor)
		for (row in toStop) {
			check(items.stopItem(row.itemId, actor)) { "停用护理措施失败: ${row.itemId}" }
		}
		return true
	}
}