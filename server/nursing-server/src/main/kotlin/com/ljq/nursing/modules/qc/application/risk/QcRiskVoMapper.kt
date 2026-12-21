package com.ljq.nursing.modules.qc.application.risk

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.modules.care.application.CareRiskTagCatalog
import com.ljq.nursing.modules.care.infra.CareRuleJdbcRepository
import com.ljq.nursing.modules.patient.infra.PatVisitRiskJdbcRepository
import com.ljq.nursing.modules.qc.api.dto.QcRiskClinicalMeasureVo
import com.ljq.nursing.modules.qc.api.dto.QcRiskMeasureTodoVo
import com.ljq.nursing.modules.qc.api.dto.QcRiskMeasureVo
import com.ljq.nursing.modules.qc.application.QcRiskCareTplCodes
import com.ljq.nursing.modules.qc.domain.QcRiskCaseStatus
import com.ljq.nursing.modules.qc.domain.QcRiskMeasureSource
import com.ljq.nursing.modules.qc.domain.QcWorkStatuses
import com.ljq.nursing.modules.qc.infra.QcRiskCaseJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcRiskMeasureJdbcRepository
import org.springframework.stereotype.Component
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 高危措施/临床已开 VO 映射（跨子服务共享）。 */
@Component
class QcRiskVoMapper(
	private val visitRiskRepo: PatVisitRiskJdbcRepository,
	private val riskTagCatalog: CareRiskTagCatalog,
	private val objectMapper: ObjectMapper,
) {
	private val zone = ZoneId.of("Asia/Shanghai")
	private val dtFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")

	fun fmt(instant: java.time.Instant?): String? =
		instant?.atZone(zone)?.toLocalDateTime()?.format(dtFmt)

	/**
	 * 模板默认 auto_exec 的风险标不进 care_item，落在 lmn_visit_risk。
	 * 就诊仍挂有本风险码时，在「临床已开」首行展示为已执行、只读。
	 */
	fun riskTagClinicalVo(row: QcRiskCaseJdbcRepository.Row): QcRiskClinicalMeasureVo? {
		val visitId = row.visitId
			?: visitRiskRepo.findVisitIdByCureNo(row.cureNo)
			?: return null
		val tag = visitRiskRepo.listByVisitId(visitId)
			.find { it.tagCode.equals(row.riskCode, ignoreCase = true) }
			?: return null
		val tplCode = QcRiskCareTplCodes.tplCodesFor(row.riskCode).firstOrNull()
		val tagName = tag.tagName?.trim()?.ifBlank { null }
			?: riskTagCatalog.displayName(row.riskCode)
			?: "${row.riskName ?: row.riskCode}风险标"
		val active = QcRiskCaseStatus.fromCode(row.status) == QcRiskCaseStatus.ACTIVE
		return QcRiskClinicalMeasureVo(
			itemId = "$RISK_TAG_ITEM_PREFIX${row.riskCode.uppercase()}",
			planId = "",
			tplCode = tplCode.orEmpty(),
			tplName = null,
			itemCode = "TAG_${row.riskCode.uppercase()}",
			itemName = tagName,
			freq = null,
			status = if (active) 1 else 2,
			statusLabel = if (active) "已执行" else "已清除",
			defaultMeasure = true,
			originLabel = "默认执行",
			executed = true,
			doneTaskCount = 1,
			startTime = fmt(row.enrolledAt),
			stopTime = fmt(row.clearedAt),
			canCancel = false,
		)
	}

	fun toClinicalVo(
		item: CareRuleJdbcRepository.ClinicalPlanItemRow,
		caseActive: Boolean,
	): QcRiskClinicalMeasureVo {
		val executed = item.doneTaskCount > 0
		val activeItem = item.itemStatus == 1
		val origin = when {
			item.autoExec -> "默认执行"
			item.sourceRuleCode.equals("QC_RISK_APPEND", ignoreCase = true) -> "质控加码"
			else -> "护士勾选"
		}
		val statusLabel = when {
			!activeItem -> "已停止"
			executed -> "已执行"
			else -> "生效中"
		}
		return QcRiskClinicalMeasureVo(
			itemId = item.itemId,
			planId = item.planId,
			tplCode = item.tplCode,
			tplName = item.tplName,
			itemCode = item.itemCode,
			itemName = item.itemName,
			freq = item.freq,
			status = item.itemStatus,
			statusLabel = statusLabel,
			defaultMeasure = item.autoExec,
			originLabel = origin,
			executed = executed,
			doneTaskCount = item.doneTaskCount,
			startTime = fmt(item.startTime),
			stopTime = fmt(item.stopTime),
			canCancel = caseActive && activeItem && !item.autoExec && !executed,
		)
	}

	fun toMeasureVo(m: QcRiskMeasureJdbcRepository.Row): QcRiskMeasureVo {
		val src = QcRiskMeasureSource.fromCode(m.source)
		return QcRiskMeasureVo(
			id = m.id,
			caseId = m.caseId,
			content = m.content,
			source = m.source,
			sourceLabel = src?.label ?: m.source,
			tplCode = m.tplCode,
			itemCode = m.itemCode,
			freq = m.freq,
			ownerEmpNo = m.ownerEmpNo,
			ownerName = m.ownerName,
			dueDate = m.dueDate?.toString(),
			status = m.status,
			statusLabel = QcWorkStatuses.measureLabel(m.status),
			doneNote = m.doneNote,
			evidenceForms = QcRiskEvidence.toEvidenceFormVos(m.evidenceForms, objectMapper),
			doneAt = fmt(m.doneAt),
			doneBy = m.doneBy,
			doneName = m.doneName,
			sortOrder = m.sortOrder,
		)
	}

	fun toTodoVo(t: QcRiskMeasureJdbcRepository.TodoRow): QcRiskMeasureTodoVo =
		QcRiskMeasureTodoVo(
			id = t.measure.id,
			caseId = t.measure.caseId,
			caseNo = t.caseNo,
			riskCode = t.riskCode,
			riskName = t.riskName,
			content = t.measure.content,
			dueDate = t.measure.dueDate?.toString(),
			wardCode = t.wardCode,
			patientName = t.patientName,
			bedNo = t.bedNo,
			cureNo = t.cureNo,
			ownerEmpNo = t.measure.ownerEmpNo,
			ownerName = t.measure.ownerName,
			evidenceForms = QcRiskEvidence.toEvidenceFormVos(t.measure.evidenceForms, objectMapper),
		)

	companion object {
		const val RISK_TAG_ITEM_PREFIX = "risk-tag:"
	}
}