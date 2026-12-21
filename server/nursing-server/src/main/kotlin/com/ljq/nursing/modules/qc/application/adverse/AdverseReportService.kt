package com.ljq.nursing.modules.qc.application.adverse

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.qc.api.dto.CreateAdverseEventRequest
import com.ljq.nursing.modules.qc.api.dto.UpdateAdverseEventRequest
import com.ljq.nursing.modules.qc.domain.AdverseEventStatus
import com.ljq.nursing.modules.qc.domain.AdverseOccurrenceKind
import com.ljq.nursing.modules.qc.infra.AdverseEventJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.dao.DuplicateKeyException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class AdverseReportService(
	private val repo: AdverseEventJdbcRepository,
	private val support: AdverseSupport,
) {
	@Transactional
	fun create(user: LoginUser, request: CreateAdverseEventRequest): Long {
		val type = support.requireType(request.eventType)
		val severity = support.requireSeverity(request.severity)
		val kind = support.resolveOccurrenceKind(request.occurrenceKind, severity)
		val occurredAt = support.parseOccurredAt(request.occurredAt)
		val title = request.title.trim()
		val description = request.description.trim()
		if (title.isEmpty() || description.isEmpty()) {
			throw BizException.badRequest("标题与描述不能为空")
		}
		val (wardCode, deptCode) = support.resolveOrgCodes(user, request.wardCode, request.deptCode)
		val snap = support.resolveVisitSnapshot(
			cureNo = request.cureNo,
			wardCode = wardCode,
			patientName = request.patientName,
			bedNo = request.bedNo,
			deptCode = deptCode,
		)
		val actor = AuditActor.of(user)
		val status = if (request.submit) AdverseEventStatus.SUBMITTED else AdverseEventStatus.DRAFT
		return insertEventWithRetry(actor) { eventNo ->
			repo.insert(
				eventNo = eventNo,
				eventType = type.code,
				severity = severity.code,
				occurrenceKind = kind.code,
				status = status.code,
				occurredAt = occurredAt,
				wardCode = snap.wardCode,
				deptCode = snap.deptCode,
				cureNo = snap.cureNo,
				patientName = snap.patientName,
				bedNo = snap.bedNo,
				title = title,
				description = description,
				immediateAction = request.immediateAction?.trim()?.ifBlank { null },
				reporterEmpNo = user.empNo,
				reporterName = user.name,
				submittedAt = if (request.submit) actor.at else null,
				actor = actor,
			)
		}
	}

	/** 发号读-改-写并发撞 event_no 唯一键时，重取新号再插一次（唯一键兜底）。 */
	private fun insertEventWithRetry(actor: AuditActor, insert: (String) -> Long): Long {
		return try {
			insert(repo.nextEventNo(actor.at))
		} catch (ex: DuplicateKeyException) {
			insert(repo.nextEventNo(actor.at))
		}
	}

	/**
	 * 发生报告文书归档：按 source_record_id 幂等生成/更新质控不良事件。
	 * 已接单及之后、以及已退回，不再覆盖正文、也不在原单重提。再报须新文书。
	 */
	@Transactional
	fun createOrUpdateFromSheetSource(
		eventType: String,
		severity: String,
		occurredAtRaw: String,
		title: String,
		description: String,
		immediateAction: String?,
		wardCode: String?,
		cureNo: String?,
		patientName: String?,
		bedNo: String?,
		sourceSheetCode: String,
		sourceRecordId: String,
		reporterEmpNo: String,
		reporterName: String,
		submit: Boolean,
		actor: AuditActor,
	): Long {
		val type = support.requireType(eventType)
		val sev = support.requireSeverity(severity)
		val kind = AdverseOccurrenceKind.defaultForSeverity(sev)
		val occurredAt = support.parseOccurredAt(occurredAtRaw)
		val t = title.trim().ifBlank { "${type.label}发生报告" }
		val desc = description.trim().ifBlank { "见关联发生报告" }
		val sourceId = sourceRecordId.trim()
		if (sourceId.isEmpty()) throw BizException.badRequest("source_record_id 不能为空")
		val snap = support.resolveVisitSnapshot(
			cureNo = cureNo,
			wardCode = wardCode,
			patientName = patientName,
			bedNo = bedNo,
			deptCode = null,
		)
		val existing = repo.findBySourceRecordId(sourceId)
		if (existing != null) {
			val st = AdverseEventStatus.fromCode(existing.status)
			if (AdverseEventStatus.isLockedAfterAccept(st)) {
				return existing.id
			}
			repo.updateContent(
				id = existing.id,
				eventType = type.code,
				severity = sev.code,
				occurrenceKind = kind.code,
				occurredAt = occurredAt,
				wardCode = snap.wardCode ?: existing.wardCode,
				deptCode = snap.deptCode ?: existing.deptCode,
				cureNo = snap.cureNo ?: existing.cureNo,
				patientName = snap.patientName ?: existing.patientName,
				bedNo = snap.bedNo ?: existing.bedNo,
				title = t,
				description = desc,
				immediateAction = immediateAction?.trim()?.ifBlank { null },
				actor = actor,
			)
			// 同一份文书再次归档：仅草稿可升为待审。已退回不在原单上重提。
			if (submit && st == AdverseEventStatus.DRAFT) {
				repo.updateStatus(
					id = existing.id,
					status = AdverseEventStatus.SUBMITTED.code,
					reviewComment = null,
					reviewerEmpNo = null,
					reviewerName = null,
					submittedAt = actor.at,
					closedAt = null,
					actor = actor,
				)
				support.notifyAdverse(existing.copy(status = AdverseEventStatus.SUBMITTED.code), "RESUBMITTED")
			}
			return existing.id
		}
		val status = if (submit) AdverseEventStatus.SUBMITTED else AdverseEventStatus.DRAFT
		return repo.insert(
			eventNo = repo.nextEventNo(actor.at),
			eventType = type.code,
			severity = sev.code,
			occurrenceKind = kind.code,
			status = status.code,
			occurredAt = occurredAt,
			wardCode = snap.wardCode,
			deptCode = snap.deptCode,
			cureNo = snap.cureNo,
			patientName = snap.patientName,
			bedNo = snap.bedNo,
			title = t,
			description = description.trim().ifBlank { desc },
			immediateAction = immediateAction?.trim()?.ifBlank { null },
			sourceSheetCode = sourceSheetCode.trim().ifBlank { null },
			sourceRecordId = sourceId,
			reporterEmpNo = reporterEmpNo.trim(),
			reporterName = reporterName.trim(),
			submittedAt = if (submit) actor.at else null,
			actor = actor,
		)
	}

	@Transactional
	fun updateMine(user: LoginUser, id: Long, request: UpdateAdverseEventRequest) {
		val row = support.requireOwnReport(user, id)
		update(user, row.id, request)
	}

	@Transactional
	fun submitMine(user: LoginUser, id: Long) {
		val row = support.requireOwnReport(user, id)
		submit(user, row.id)
		support.notifyAdverse(
			row.copy(
				status = AdverseEventStatus.SUBMITTED.code,
				reviewComment = null,
				reviewerEmpNo = null,
				reviewerName = null,
			),
			"RESUBMITTED",
		)
	}

	@Transactional
	fun update(user: LoginUser, id: Long, request: UpdateAdverseEventRequest) {
		val row = support.requireRow(id)
		support.assertOwnOrReadable(user, row)
		val st = support.requireStatus(row.status)
		if (st != AdverseEventStatus.DRAFT) {
			throw BizException.conflict("仅草稿可修改；已退回请新填发生报告文书")
		}
		if (!user.reserved && !row.reporterEmpNo.equals(user.empNo, ignoreCase = true)) {
			throw BizException.forbidden("只能修改本人上报的事件")
		}
		val type = support.requireType(request.eventType)
		val severity = support.requireSeverity(request.severity)
		val kind = support.resolveOccurrenceKind(request.occurrenceKind, severity)
		val occurredAt = support.parseOccurredAt(request.occurredAt)
		val (wardCode, deptCode) = support.resolveOrgCodes(user, request.wardCode, request.deptCode)
		repo.updateContent(
			id = id,
			eventType = type.code,
			severity = severity.code,
			occurrenceKind = kind.code,
			occurredAt = occurredAt,
			wardCode = wardCode,
			deptCode = deptCode,
			cureNo = request.cureNo?.trim()?.ifBlank { null },
			patientName = request.patientName?.trim()?.ifBlank { null },
			bedNo = request.bedNo?.trim()?.ifBlank { null },
			title = request.title.trim(),
			description = request.description.trim(),
			immediateAction = request.immediateAction?.trim()?.ifBlank { null },
			actor = AuditActor.of(user),
		)
	}

	@Transactional
	fun submit(user: LoginUser, id: Long) {
		val row = support.requireRow(id)
		support.assertOwnOrReadable(user, row)
		val st = support.requireStatus(row.status)
		if (st != AdverseEventStatus.DRAFT) {
			throw BizException.conflict("当前状态不可提交；已退回请新填发生报告文书")
		}
		if (!user.reserved && !row.reporterEmpNo.equals(user.empNo, ignoreCase = true)) {
			throw BizException.forbidden("只能提交本人上报的事件")
		}
		val actor = AuditActor.of(user)
		repo.updateStatus(
			id = id,
			status = AdverseEventStatus.SUBMITTED.code,
			reviewComment = null,
			reviewerEmpNo = null,
			reviewerName = null,
			submittedAt = actor.at,
			closedAt = null,
			actor = actor,
		)
	}
}