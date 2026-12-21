package com.ljq.nursing.modules.qc.application.adverse

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.care.application.AdverseEvidenceForm
import com.ljq.nursing.modules.care.application.EvidenceForms
import com.ljq.nursing.modules.dept.infra.DeptJdbcRepository
import com.ljq.nursing.modules.qc.api.dto.AdverseActionTodoVo
import com.ljq.nursing.modules.qc.api.dto.AdverseActionVo
import com.ljq.nursing.modules.qc.api.dto.AdverseEvidenceFormVo
import com.ljq.nursing.modules.qc.api.dto.AdverseEventVo
import com.ljq.nursing.modules.qc.api.dto.AdverseRcaVo
import com.ljq.nursing.modules.qc.api.dto.SaveAdverseActionRequest
import com.ljq.nursing.modules.qc.application.AdverseEventTypeCatalog
import com.ljq.nursing.modules.qc.domain.AdverseEventSeverity
import com.ljq.nursing.modules.qc.domain.AdverseEventStatus
import com.ljq.nursing.modules.qc.domain.AdverseFishbone
import com.ljq.nursing.modules.qc.domain.AdverseFollowupResult
import com.ljq.nursing.modules.qc.domain.AdverseOccurrenceKind
import com.ljq.nursing.modules.qc.domain.AdverseResponsibility
import com.ljq.nursing.modules.qc.domain.QcWorkStatuses
import com.ljq.nursing.modules.qc.infra.AdverseActionJdbcRepository
import com.ljq.nursing.modules.qc.infra.AdverseEventJdbcRepository
import com.ljq.nursing.modules.qc.infra.AdverseRcaJdbcRepository
import org.springframework.stereotype.Component

/** 不良事件 VO 映射与措施证据模板编码（跨子服务共享）。 */
@Component
class AdverseVoMapper(
	private val rcaRepo: AdverseRcaJdbcRepository,
	private val actionRepo: AdverseActionJdbcRepository,
	private val depts: DeptJdbcRepository,
	private val beds: BedJdbcRepository,
	private val eventTypes: AdverseEventTypeCatalog,
	private val objectMapper: ObjectMapper,
) {
	fun toVo(
		row: AdverseEventJdbcRepository.Row,
		deptCache: MutableMap<String, DeptJdbcRepository.DeptRow?> = HashMap(),
		visitCache: MutableMap<String, BedJdbcRepository.VisitRow?> = HashMap(),
		includeDetail: Boolean = false,
	): AdverseEventVo {
		val typeLabel = eventTypes.displayName(row.eventType)
		val severity = AdverseEventSeverity.fromCode(row.severity)
		val kind = AdverseOccurrenceKind.fromCode(row.occurrenceKind)
		val status = AdverseEventStatus.fromCode(row.status)
		val visit = row.cureNo?.trim()?.takeIf { it.isNotEmpty() }?.let { cure ->
			visitCache.getOrPut(cure) {
				try {
					beds.findOnBedVisitByCureNo(cure)
				} catch (_: Exception) {
					null
				}
			}
		}
		val patientName = row.patientName?.trim()?.ifBlank { null } ?: visit?.patientName?.trim()?.ifBlank { null }
		val bedNo = row.bedNo?.trim()?.ifBlank { null } ?: visit?.bedNo?.trim()?.ifBlank { null }
		val wardCode = row.wardCode?.trim()?.ifBlank { null } ?: visit?.wardCode?.trim()?.ifBlank { null }
		val deptCode = row.deptCode?.trim()?.ifBlank { null }
			?: visit?.deptCode?.trim()?.ifBlank { null }
			?: visit?.wardDeptCode?.trim()?.ifBlank { null }
		val wardName = wardCode?.let { code ->
			deptCache.getOrPut(code) { depts.findByCode(code) }?.name
		}
		val deptName = deptCode?.let { code ->
			deptCache.getOrPut(code) { depts.findByCode(code) }?.name
		} ?: visit?.deptName?.trim()?.ifBlank { null }
		val rca = if (includeDetail) rcaRepo.findByEventId(row.id)?.let { toRcaVo(it) } else null
		val actions = if (includeDetail) actionRepo.listByEventId(row.id).map { toActionVo(it) } else emptyList()
		return AdverseEventVo(
			id = row.id,
			eventNo = row.eventNo,
			eventType = row.eventType,
			eventTypeLabel = typeLabel,
			severity = row.severity,
			severityLabel = severity?.label ?: row.severity,
			occurrenceKind = row.occurrenceKind,
			occurrenceKindLabel = kind?.label ?: row.occurrenceKind,
			status = row.status,
			statusLabel = status?.label ?: row.status,
			occurredAt = row.occurredAt,
			wardCode = wardCode,
			wardName = wardName,
			deptCode = deptCode,
			deptName = deptName,
			cureNo = row.cureNo?.trim()?.ifBlank { null } ?: visit?.cureNo?.trim()?.ifBlank { null },
			patientName = patientName,
			bedNo = bedNo,
			patientSex = visit?.sex?.trim()?.ifBlank { null },
			patientAge = visit?.ageText?.trim()?.ifBlank { null },
			title = row.title,
			description = row.description,
			immediateAction = row.immediateAction,
			reviewComment = row.reviewComment,
			sourceSheetCode = row.sourceSheetCode,
			sourceRecordId = row.sourceRecordId,
			reporterEmpNo = row.reporterEmpNo,
			reporterName = row.reporterName,
			reviewerEmpNo = row.reviewerEmpNo,
			reviewerName = row.reviewerName,
			submittedAt = row.submittedAt,
			closedAt = row.closedAt,
			createTime = row.createTime,
			updateTime = row.updateTime,
			rca = rca,
			actions = actions,
		)
	}

	fun toRcaVo(row: AdverseRcaJdbcRepository.Row): AdverseRcaVo {
		val resp = AdverseResponsibility.fromCode(row.responsibility)
		val bone = AdverseFishbone.fromJson(row.fishboneJson, objectMapper)
		return AdverseRcaVo(
			id = row.id,
			eventId = row.eventId,
			reviewSummary = row.reviewSummary,
			directCause = row.directCause,
			rootCause = row.rootCause,
			fishbone = if (bone.isEmpty()) null else bone.causes,
			responsibility = row.responsibility,
			responsibilityLabel = resp?.label,
			finalized = row.finalized,
			analystEmpNo = row.analystEmpNo,
			analystName = row.analystName,
			analyzedAt = row.analyzedAt,
		)
	}

	fun encodeEvidence(request: SaveAdverseActionRequest): String? =
		EvidenceForms.encode(
			request.evidenceReqs.map {
				EvidenceForms.Input(
					name = it.name,
					reqs = AdverseEvidenceForm.Reqs(
						note = it.requireNote,
						photo = it.requirePhoto,
						video = it.requireVideo,
						file = it.requireFile,
					),
				)
			},
			objectMapper,
		)

	fun toEvidenceFormVos(raw: String?): List<AdverseEvidenceFormVo> =
		EvidenceForms.read(raw, objectMapper).map { form ->
			AdverseEvidenceFormVo(
				key = form.key,
				name = form.name,
				config = form.config,
				data = form.data,
				labels = AdverseEvidenceForm.reqLabels(form.config, objectMapper),
				hasMedia = AdverseEvidenceForm.hasMediaItems(form.config, objectMapper),
				status = form.status,
				statusLabel = EvidenceForms.statusLabel(form.status),
				done = form.status == EvidenceForms.STATUS_DONE,
			)
		}

	fun toActionVo(row: AdverseActionJdbcRepository.Row): AdverseActionVo {
		val fu = AdverseFollowupResult.fromCode(row.followupResult)
		return AdverseActionVo(
			id = row.id,
			eventId = row.eventId,
			content = row.content,
			ownerEmpNo = row.ownerEmpNo,
			ownerName = row.ownerName,
			dueDate = row.dueDate,
			evidenceForms = toEvidenceFormVos(row.evidenceForms),
			status = row.status,
			statusLabel = QcWorkStatuses.actionLabel(row.status),
			doneAt = row.doneAt,
			followupResult = row.followupResult,
			followupResultLabel = fu?.label,
			followupNote = row.followupNote,
			followupEmpNo = row.followupEmpNo,
			followupName = row.followupName,
			followupAt = row.followupAt,
			sortOrder = row.sortOrder,
		)
	}

	fun toTodoVo(row: AdverseActionJdbcRepository.TodoRow): AdverseActionTodoVo {
		val action = row.action
		val eventSt = AdverseEventStatus.fromCode(row.eventStatus)
		return AdverseActionTodoVo(
			id = action.id,
			eventId = action.eventId,
			eventNo = row.eventNo,
			eventTitle = row.eventTitle,
			eventStatus = row.eventStatus,
			eventStatusLabel = eventSt?.label ?: row.eventStatus,
			eventType = row.eventType,
			eventTypeLabel = eventTypes.displayName(row.eventType),
			content = action.content,
			ownerEmpNo = action.ownerEmpNo,
			ownerName = action.ownerName,
			dueDate = action.dueDate,
			evidenceForms = toEvidenceFormVos(action.evidenceForms),
			status = action.status,
			statusLabel = QcWorkStatuses.actionLabel(action.status),
			followupResult = action.followupResult,
			followupNote = action.followupNote,
			wardCode = row.wardCode,
			deptCode = row.deptCode,
			cureNo = row.cureNo,
			patientName = row.patientName,
			bedNo = row.bedNo,
			sortOrder = action.sortOrder,
		)
	}
}