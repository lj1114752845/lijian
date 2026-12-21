package com.ljq.nursing.modules.care.application.action

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.care.application.CareEventContext
import com.ljq.nursing.modules.care.application.CareFlowAction
import com.ljq.nursing.modules.care.application.CareRuleDef
import com.ljq.nursing.modules.qc.application.AdverseEventService
import com.ljq.nursing.modules.qc.application.AdverseEventTypeCatalog
import com.ljq.nursing.modules.sheet.application.extract.SheetExtractService
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Lazy
import org.springframework.stereotype.Component

/**
 * 发生报告归档 → 质控不良事件（幂等）。
 * 原 CareRuleEngine.executeCreateAdverse，行为不变；
 * 运行于引擎 dispatch 的 REQUIRES_NEW 事务内。
 */
@Component
class AdverseCreateAction(
	private val adverseEventTypeCatalog: AdverseEventTypeCatalog,
	@Lazy private val adverseEvents: AdverseEventService,
	private val sheetExtract: SheetExtractService,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	fun executeCreateAdverse(
		action: CareFlowAction,
		rule: CareRuleDef,
		ctx: CareEventContext,
		actor: AuditActor,
	): Long? {
		val eventType = action.raw["eventType"]?.toString()?.trim().orEmpty()
		if (eventType.isEmpty()) {
			throw com.ljq.nursing.common.exception.BizException.badRequest(
				"createAdverse 缺少 eventType rule=${rule.code}",
			)
		}
		if (ctx.recordId.isBlank()) {
			throw com.ljq.nursing.common.exception.BizException.badRequest(
				"createAdverse 缺少 recordId rule=${rule.code} sheet=${ctx.sheetCode}",
			)
		}
		val extractCtx = com.ljq.nursing.modules.sheet.application.extract.SheetExtractContext.build(
			sheetCode = ctx.sheetCode,
			recordId = ctx.recordId,
			cureNo = ctx.cureNo,
			score = ctx.score,
			cells = ctx.details,
		)
		// 抽数脚本按事件类型取元数据 reserved1；未配置/出错由 extractAdverse 直接报错，无全局回落
		val ex = sheetExtract.extractAdverse(
			eventType = eventType,
			script = adverseEventTypeCatalog.scriptOf(eventType),
			context = extractCtx,
		)
		fun exOr(key: String, alt: String? = null): String? =
			ex[key]?.trim()?.ifBlank { null } ?: alt?.trim()?.ifBlank { null }
		val occurredAt = exOr("occurredAt")
		if (occurredAt.isNullOrBlank()) {
			throw com.ljq.nursing.common.exception.BizException.badRequest(
				"不良事件抽数缺少发生时间（类型 $eventType 的抽数脚本）rule=${rule.code}",
			)
		}
		val severity = exOr("severity")?.uppercase() ?: "III"
		val description = exOr("description") ?: "见发生报告 ${ctx.sheetCode}"
		val immediate = exOr("immediateAction")
		val title = exOr("title")
			?: action.raw["title"]?.toString()?.trim()?.ifBlank { null }
			?: "${ctx.sheetCode} 发生报告"
		val submit = when (val raw = action.raw["submit"]) {
			null -> true
			is Boolean -> raw
			else -> raw.toString().equals("true", ignoreCase = true)
		}
		return try {
			adverseEvents.createOrUpdateFromSheetSource(
				eventType = eventType,
				severity = severity,
				occurredAtRaw = occurredAt,
				title = title,
				description = description,
				immediateAction = immediate,
				wardCode = ctx.wardCode,
				cureNo = ctx.cureNo,
				patientName = exOr("patientName"),
				bedNo = exOr("bedNo"),
				sourceSheetCode = ctx.sheetCode,
				sourceRecordId = ctx.recordId,
				reporterEmpNo = ctx.operatorEmpNo,
				reporterName = ctx.operatorName,
				submit = submit,
				actor = actor,
			)
		} catch (e: Exception) {
			// 任何失败都不静默：归档规则可继续，但事件未立案必须可见
			log.error("createAdverse 失败 rule={} sheet={} err={}", rule.code, ctx.sheetCode, e.message)
			throw com.ljq.nursing.common.exception.BizException.badRequest(
				"不良事件立案失败：${e.message ?: "未知错误"} rule=${rule.code}",
			)
		}
	}
}