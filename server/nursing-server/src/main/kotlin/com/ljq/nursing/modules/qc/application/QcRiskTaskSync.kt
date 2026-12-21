package com.ljq.nursing.modules.qc.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.care.application.CareBeforeComplete
import com.ljq.nursing.modules.care.application.CareEvidenceReqs
import com.ljq.nursing.modules.care.application.CareFreq
import com.ljq.nursing.modules.nursetask.application.NurseTaskMeta
import com.ljq.nursing.modules.nursetask.application.NurseTaskSourceTypes
import com.ljq.nursing.modules.nursetask.application.NurseTaskTypes
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcRiskCaseJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcRiskMeasureJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import org.springframework.stereotype.Component

/**
 * 高危加码 → 护理任务（不增表列）：
 * - 自定义一次性：`source_type=RISK_MEASURE` + measureId；交证/扫码走任务 payload（同护理措施）
 * - 已开护理计划：给该措施未完成任务合并 qcOrigin / risk* payload；一次性可改 RISK_MEASURE
 */
@Component
class QcRiskTaskSync(
	private val tasks: NurseTaskJdbcRepository,
	private val mapper: ObjectMapper,
	private val realtime: RealtimePublisher,
	private val sysConfig: SysConfigService,
) {
	fun syncOpen(
		caseRow: QcRiskCaseJdbcRepository.Row,
		measure: QcRiskMeasureJdbcRepository.Row,
		actor: AuditActor,
		patientValues: Map<String, String>? = null,
		careItemId: String? = null,
		oneshot: Boolean = true,
	) {
		val origin = originPayloadNode(caseRow, measure)
		if (!careItemId.isNullOrBlank()) {
			tagCareItemTasks(careItemId, measure.id, oneshot, origin, actor)
			notifyTask(caseRow, measure)
			return
		}
		val values = patientValues ?: tasks.findPatientValues(caseRow.cureNo)
		val patientId = values["patientId"].orEmpty()
		val visitId = caseRow.visitId?.toString()
		val dueGrace = NurseTaskMeta.stDueMinutes(sysConfig)
		val planAt = actor.at
		val dueAt = if (dueGrace > 0) planAt.plusSeconds(dueGrace.toLong() * 60) else planAt
		val riskLabel = caseRow.riskName?.trim()?.ifBlank { null } ?: caseRow.riskCode
		tasks.upsertExternal(
			NurseTaskJdbcRepository.ExternalTaskInsert(
				taskType = NurseTaskTypes.PATROL,
				title = "高危防护·$riskLabel",
				content = measure.content,
				usageText = null,
				freq = measure.freq?.trim()?.ifBlank { null } ?: CareFreq.ONCE,
				patientId = patientId,
				visitId = visitId,
				cureNo = caseRow.cureNo,
				wardCode = caseRow.wardCode,
				planTime = planAt,
				dueTime = dueAt,
				assigneeEmpNo = measure.ownerEmpNo,
				assigneeName = measure.ownerName,
				sourceType = NurseTaskSourceTypes.RISK_MEASURE,
				sourceRefId = measure.id.toString(),
				sourceEvent = QcRiskTaskOrigin.RULE_CODE,
				sourceSubCode = QcRiskTaskOrigin.RULE_CODE,
				sheetCode = null,
				payload = buildLedgerTaskPayload(measure.evidenceForms, origin),
			),
			actor,
		)
		notifyTask(caseRow, measure)
	}

	fun cancel(measureId: Long, actor: AuditActor) {
		tasks.cancelPendingBySourceExact(NurseTaskSourceTypes.RISK_MEASURE, measureId.toString(), actor)
	}

	fun complete(measureId: Long, actor: AuditActor) {
		tasks.completeBySource(NurseTaskSourceTypes.RISK_MEASURE, measureId.toString(), actor)
	}

	/** 护理任务完成后回写台账 未完成 → 已完成（幂等）。 */
	fun onNurseTaskCompleted(
		measureId: Long,
		actor: AuditActor,
		measureRepo: QcRiskMeasureJdbcRepository,
		caseRepo: QcRiskCaseJdbcRepository,
	) {
		val measure = measureRepo.findByIdForUpdate(measureId) ?: return
		if (measure.status != WorkStatus.PENDING) return
		measureRepo.markDone(measure.id, null, actor)
		val caseRow = caseRepo.findById(measure.caseId) ?: return
		try {
			realtime.riskChanged(
				wardCode = caseRow.wardCode,
				cureNo = caseRow.cureNo,
				op = "MEASURE_DONE",
				caseId = caseRow.id,
				caseNo = caseRow.caseNo,
				measureId = measure.id,
				ownerEmpNo = measure.ownerEmpNo,
			)
		} catch (_: Exception) {
			// ignore
		}
	}

	fun loadPatientValues(cureNo: String): Map<String, String> =
		tasks.findPatientValues(cureNo.trim())

	fun clearAssigneesByCureNo(cureNo: String, actor: AuditActor): Int {
		val n = tasks.clearAssigneeByCureNo(cureNo, actor)
		if (n > 0) {
			realtime.taskChanged(cureNo.trim(), op = "UPDATE", taskId = null, status = null)
		}
		return n
	}

	fun tagCareItemTasks(
		careItemId: String,
		measureId: Long,
		oneshot: Boolean,
		origin: ObjectNode,
		actor: AuditActor,
	) {
		for (row in tasks.listOpenByCareItemId(careItemId)) {
			val merged = mergePayload(row.payload, origin)
			tasks.markQcRiskOrigin(row.id, oneshot, measureId, merged, actor)
		}
	}

	fun originPayloadNode(
		caseRow: QcRiskCaseJdbcRepository.Row,
		measure: QcRiskMeasureJdbcRepository.Row,
	): ObjectNode {
		val node = mapper.createObjectNode()
		node.put(QcRiskTaskOrigin.PAYLOAD_QC_ORIGIN, true)
		node.put(QcRiskTaskOrigin.PAYLOAD_CASE_ID, caseRow.id)
		node.put(QcRiskTaskOrigin.PAYLOAD_CASE_NO, caseRow.caseNo)
		node.put(QcRiskTaskOrigin.PAYLOAD_RISK_CODE, caseRow.riskCode)
		caseRow.riskName?.trim()?.takeIf { it.isNotEmpty() }?.let {
			node.put(QcRiskTaskOrigin.PAYLOAD_RISK_NAME, it)
		}
		node.put(QcRiskTaskOrigin.PAYLOAD_MEASURE_ID, measure.id)
		return node
	}

	/** 台账 evidence_forms → 任务 payload（evidenceForms + 空 beforeComplete）。 */
	private fun buildLedgerTaskPayload(evidenceForms: String?, origin: ObjectNode): String {
		val root = origin.deepCopy()
		if (!evidenceForms.isNullOrBlank()) {
			try {
				root.set<JsonNode>(CareEvidenceReqs.PAYLOAD_FORMS_KEY, mapper.readTree(evidenceForms))
			} catch (_: Exception) {
				// ignore bad snapshot
			}
		}
		root.set<JsonNode>(CareBeforeComplete.PAYLOAD_KEY, mapper.createArrayNode())
		return mapper.writeValueAsString(root)
	}

	private fun mergePayload(base: String?, origin: ObjectNode): String {
		val root = try {
			if (base.isNullOrBlank()) mapper.createObjectNode()
			else {
				val n = mapper.readTree(base)
				if (n is ObjectNode) n else mapper.createObjectNode()
			}
		} catch (_: Exception) {
			mapper.createObjectNode()
		}
		origin.fields().forEachRemaining { (k, v) -> root.set<JsonNode>(k, v) }
		return mapper.writeValueAsString(root)
	}

	private fun notifyTask(
		caseRow: QcRiskCaseJdbcRepository.Row,
		measure: QcRiskMeasureJdbcRepository.Row,
	) {
		try {
			realtime.taskChanged(
				cureNo = caseRow.cureNo,
				op = "UPSERT",
				taskId = null,
				status = null,
				wardCode = caseRow.wardCode,
			)
			realtime.riskChanged(
				wardCode = caseRow.wardCode,
				cureNo = caseRow.cureNo,
				op = "MEASURE_UPSERT",
				caseId = caseRow.id,
				caseNo = caseRow.caseNo,
				measureId = measure.id,
				ownerEmpNo = measure.ownerEmpNo,
			)
		} catch (_: Exception) {
			// ignore
		}
	}
}
