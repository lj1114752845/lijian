package com.ljq.nursing.modules.qc.application.adverse

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.qc.api.dto.AdverseEventReviewRequest
import com.ljq.nursing.modules.qc.api.dto.SaveAdverseRcaRequest
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.qc.domain.AdverseEventStatus
import com.ljq.nursing.modules.qc.domain.AdverseFishbone
import com.ljq.nursing.modules.qc.domain.AdverseFollowupResult
import com.ljq.nursing.modules.qc.domain.AdverseResponsibility
import com.ljq.nursing.modules.qc.infra.AdverseActionJdbcRepository
import com.ljq.nursing.modules.qc.infra.AdverseEventJdbcRepository
import com.ljq.nursing.modules.qc.infra.AdverseRcaJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class AdverseReviewService(
	private val repo: AdverseEventJdbcRepository,
	private val rcaRepo: AdverseRcaJdbcRepository,
	private val actionRepo: AdverseActionJdbcRepository,
	private val support: AdverseSupport,
	private val objectMapper: ObjectMapper,
) {
	/** 待处理通过 → 进入分析 */
	@Transactional
	fun startAnalysis(user: LoginUser, id: Long, request: AdverseEventReviewRequest) {
		val row = support.requireRow(id)
		support.assertReadable(user, row)
		if (AdverseEventStatus.fromCode(row.status) != AdverseEventStatus.SUBMITTED) {
			throw BizException.conflict("仅待处理可进入分析")
		}
		val actor = AuditActor.of(user)
		repo.updateStatus(
			id = id,
			status = AdverseEventStatus.ANALYZING.code,
			reviewComment = request.comment?.trim()?.ifBlank { row.reviewComment },
			reviewerEmpNo = user.empNo,
			reviewerName = user.name,
			submittedAt = null,
			closedAt = null,
			actor = actor,
		)
	}

	@Transactional
	fun returnBack(user: LoginUser, id: Long, request: AdverseEventReviewRequest) {
		val row = support.requireRow(id)
		support.assertReadable(user, row)
		val st = support.requireStatus(row.status)
		if (st != AdverseEventStatus.SUBMITTED && st != AdverseEventStatus.ANALYZING) {
			throw BizException.conflict("当前状态不可退回")
		}
		val comment = request.comment?.trim().orEmpty()
		if (comment.isEmpty()) {
			throw BizException.badRequest("退回须填写意见")
		}
		val actor = AuditActor.of(user)
		repo.updateStatus(
			id = id,
			status = AdverseEventStatus.RETURNED.code,
			reviewComment = comment,
			reviewerEmpNo = user.empNo,
			reviewerName = user.name,
			submittedAt = null,
			closedAt = null,
			actor = actor,
		)
		support.notifyAdverse(
			row.copy(
				status = AdverseEventStatus.RETURNED.code,
				reviewComment = comment,
				reviewerEmpNo = user.empNo,
				reviewerName = user.name,
			),
			"RETURNED",
		)
	}

	@Transactional
	fun saveRca(user: LoginUser, id: Long, request: SaveAdverseRcaRequest) {
		val row = support.requireRow(id)
		support.assertReadable(user, row)
		val st = support.requireStatus(row.status)
		if (st != AdverseEventStatus.ANALYZING) {
			throw BizException.conflict("仅分析中可编辑 RCA")
		}
		val existing = rcaRepo.findByEventId(id)
		if (existing?.finalized == true) {
			throw BizException.conflict("RCA 已定稿，不可再改")
		}
		val resp = request.responsibility?.trim()?.takeIf { it.isNotEmpty() }?.let {
			AdverseResponsibility.fromCode(it)?.code
				?: throw BizException.badRequest("责任归属不正确")
		}
		val actor = AuditActor.of(user)
		val reviewSummary = request.reviewSummary?.trim()?.ifBlank { null }
		val directCause = request.directCause?.trim()?.ifBlank { null }
		val rootCause = request.rootCause?.trim()?.ifBlank { null }
		val fishbone = request.fishbone?.let { AdverseFishbone(it).normalized() }
		val fishboneJson = AdverseFishbone.toJson(fishbone, objectMapper)
		if (request.finalize) {
			if (directCause.isNullOrBlank() || rootCause.isNullOrBlank()) {
				throw BizException.badRequest("定稿须填写直接原因与根本原因")
			}
			rcaRepo.finalize(id, reviewSummary, directCause, rootCause, fishboneJson, resp, actor)
			repo.updateStatus(
				id = id,
				status = AdverseEventStatus.IMPROVING.code,
				reviewComment = row.reviewComment,
				reviewerEmpNo = user.empNo,
				reviewerName = user.name,
				submittedAt = null,
				closedAt = null,
				actor = actor,
			)
		} else {
			rcaRepo.upsertDraft(id, reviewSummary, directCause, rootCause, fishboneJson, resp, actor)
		}
	}

	/** 已完成但仍标着无效/部分有效：须先打回责任人修改。 */
	private fun assertNoWeakDoneFollowups(eventId: Long) {
		val pendingReturn = actionRepo.listByEventId(eventId).firstOrNull { action ->
			if (action.status != WorkStatus.DONE) return@firstOrNull false
			val result = AdverseFollowupResult.fromCode(action.followupResult) ?: return@firstOrNull false
			result == AdverseFollowupResult.PARTIAL || result == AdverseFollowupResult.INEFFECTIVE
		} ?: return
		val label = AdverseFollowupResult.fromCode(pendingReturn.followupResult)?.label ?: "无效"
		throw BizException.conflict("存在${label}的措施，请打回责任人修改并重新追踪至有效后再结案")
	}

	@Transactional
	fun close(user: LoginUser, id: Long, request: AdverseEventReviewRequest) {
		val row = support.requireRow(id)
		support.assertReadable(user, row)
		val st = support.requireStatus(row.status)
		if (st != AdverseEventStatus.IMPROVING) {
			throw BizException.conflict("仅整改中可结案（请先完成措施与效果追踪）")
		}
		if (actionRepo.countByEvent(id) < 1) {
			throw BizException.conflict("无整改措施，不能结案")
		}
		if (actionRepo.countOpenByEvent(id) > 0) {
			throw BizException.conflict("仍有未完成的整改措施")
		}
		if (actionRepo.countMissingFollowupByEvent(id) > 0) {
			throw BizException.conflict("仍有措施未填写追踪结论")
		}
		assertNoWeakDoneFollowups(id)
		val actor = AuditActor.of(user)
		val comment = request.comment?.trim()?.ifBlank { row.reviewComment }
		repo.updateStatus(
			id = id,
			status = AdverseEventStatus.CLOSED.code,
			reviewComment = comment,
			reviewerEmpNo = user.empNo,
			reviewerName = user.name,
			submittedAt = null,
			closedAt = actor.at,
			actor = actor,
		)
		support.notifyAdverse(
			row.copy(
				status = AdverseEventStatus.CLOSED.code,
				reviewComment = comment,
				reviewerEmpNo = user.empNo,
				reviewerName = user.name,
				closedAt = actor.at,
			),
			"CLOSED",
		)
	}
}