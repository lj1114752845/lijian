package com.ljq.nursing.modules.care.application.action

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.care.application.CareEventContext
import com.ljq.nursing.modules.care.application.CareRiskTagAction
import com.ljq.nursing.modules.care.application.CareRiskTagCatalog
import com.ljq.nursing.modules.care.application.CareWhenEvaluator
import com.ljq.nursing.modules.care.application.trigger.TriggerSource
import com.ljq.nursing.modules.patient.infra.PatVisitRiskJdbcRepository
import com.ljq.nursing.modules.qc.application.QcRiskService
import com.ljq.nursing.modules.qc.domain.QcRiskLevel
import com.ljq.nursing.modules.qc.domain.QcRiskSource
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Lazy
import org.springframework.stereotype.Component
import java.time.Instant

/**
 * 风险标动作：打/清就诊风险标，并按等级入册质控在监个案。
 * 运行于引擎 dispatch 的 REQUIRES_NEW 事务内。
 */
@Component
class RiskTagAction(
	private val riskRepo: PatVisitRiskJdbcRepository,
	private val riskTags: CareRiskTagCatalog,
	private val whenEval: CareWhenEvaluator,
	@Lazy private val qcRisk: QcRiskService,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	fun applyRisk(tag: CareRiskTagAction, ctx: CareEventContext, actor: AuditActor) {
		val meta = riskTags.findEnabled(tag.code) ?: run {
			log.warn("跳过风险标（元数据未启用）code={} action={}", tag.code, tag.action)
			return
		}
		val visitId = ctx.visitId?.toLongOrNull()
			?: riskRepo.findVisitIdByCureNo(ctx.cureNo)
			?: return
		when (tag.action.lowercase()) {
			"set" -> {
				val display = meta.name.trim().ifBlank { null }
					?: tag.name?.trim()?.ifBlank { null }
					?: meta.code
				// 规则产物统一 SHEET 源（与文书评估打标一致）
				riskRepo.upsert(visitId, meta.code, display, "SHEET", actor)
				riskRepo.refreshVisitRiskTagsSnapshot(visitId)
				val level = resolveQcRiskLevel(tag.level, ctx)
				if (level != null) {
					val sheet = ctx.source as? TriggerSource.Sheet
					qcRisk.ensureActiveFromTag(
						cureNo = ctx.cureNo,
						riskCode = meta.code,
						source = QcRiskSource.RULE,
						actor = actor,
						riskLevel = level,
						sourceRecordId = sheet?.recordId,
						assessedAt = sheet?.recordTime ?: sheet?.submitTime,
						submittedAt = sheet?.submitTime ?: sheet?.signTime,
					)
				}
			}
			"clear" -> {
				riskRepo.deleteByVisitTagSource(visitId, meta.code, "SHEET")
				riskRepo.refreshVisitRiskTagsSnapshot(visitId)
				// 清标不自动转归：须质控确认措施完成后再转归
			}
		}
	}

	/**
	 * 质控入册等级：规则 then 显式 level 优先；否则从文书 LEVEL（H/M 或 高危/中危）推断。
	 * 低危（L/低危）返回 null —— 只打风险标、不入册质控在监个案；
	 * 未标注等级时沿用既有缺省 MEDIUM。
	 */
	fun resolveQcRiskLevel(tagLevel: String?, ctx: CareEventContext): QcRiskLevel? {
		QcRiskLevel.fromCode(tagLevel)?.let { return it }
		val levelCell = ctx.details["LEVEL"] ?: ctx.details["level"]
		val raw = sequenceOf("value", "Value", "text", "Text")
			.mapNotNull { k -> levelCell?.get(k)?.toString()?.trim()?.ifBlank { null } }
			.firstOrNull()
			.orEmpty()
		return when (whenEval.normalizeLevelToken(raw)) {
			"H" -> QcRiskLevel.HIGH
			"M" -> QcRiskLevel.MEDIUM
			"L" -> null
			else -> QcRiskLevel.MEDIUM
		}
	}
}