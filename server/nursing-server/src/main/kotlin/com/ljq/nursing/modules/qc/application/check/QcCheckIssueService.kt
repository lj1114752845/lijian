package com.ljq.nursing.modules.qc.application.check

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.care.application.EvidenceForms
import com.ljq.nursing.modules.qc.api.dto.AdverseEvidenceReqItem
import com.ljq.nursing.modules.qc.api.dto.AssignQcCheckIssueRequest
import com.ljq.nursing.modules.qc.api.dto.CompleteQcCheckIssueRequest
import com.ljq.nursing.modules.qc.api.dto.CompleteQcCheckItemRequest
import com.ljq.nursing.modules.qc.api.dto.FollowupQcCheckIssueRequest
import com.ljq.nursing.modules.qc.api.dto.QcCheckIssueDetailVo
import com.ljq.nursing.modules.qc.api.dto.QcCheckIssueTodoVo
import com.ljq.nursing.modules.qc.api.dto.QcCheckItemTodoVo
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckIssueRequest
import com.ljq.nursing.modules.qc.application.QcCheckIssueProgress
import com.ljq.nursing.modules.qc.application.QcCheckItemProgress
import com.ljq.nursing.modules.qc.domain.QcCheckIssueFollowupResult
import com.ljq.nursing.modules.qc.domain.QcCheckIssueSeverity
import com.ljq.nursing.modules.qc.domain.QcCheckPlanStatus
import com.ljq.nursing.modules.qc.domain.QcCheckRecordStatus
import com.ljq.nursing.modules.qc.domain.QcChecklistItemRole
import com.ljq.nursing.modules.qc.domain.QcWorkStatuses
import com.ljq.nursing.modules.qc.infra.QcCheckPlanJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcChecklistJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class QcCheckIssueService(
	private val checklistRepo: QcChecklistJdbcRepository,
	private val planRepo: QcCheckPlanJdbcRepository,
	private val access: QcCheckAccess,
	private val voMapper: QcCheckVoMapper,
	private val issueProgress: QcCheckIssueProgress,
	private val itemProgress: QcCheckItemProgress,
	private val realtime: RealtimePublisher,
	private val objectMapper: ObjectMapper,
) {
	/** 整改中新增问题。 */
	@Transactional
	fun createIssue(user: LoginUser, planId: Long, request: SaveQcCheckIssueRequest): Long {
		val plan = access.requirePlan(planId)
		access.assertReadable(user, plan)
		if (QcCheckPlanStatus.fromCode(plan.status) != QcCheckPlanStatus.IMPROVING) {
			throw BizException.conflict("仅整改中可添加问题")
		}
		val record = planRepo.findRecordByPlanId(planId)
			?: throw BizException.badRequest("检查记录不存在")
		val items = checklistRepo.listItems(record.checklistId).associateBy { it.id }
		val actor = AuditActor.of(user)
		return insertOneIssue(record.id, items, request, actor)
	}

	/** 整改中删除尚未完成的问题。 */
	@Transactional
	fun deleteIssue(user: LoginUser, planId: Long, issueId: Long) {
		val plan = access.requirePlan(planId)
		access.assertReadable(user, plan)
		if (QcCheckPlanStatus.fromCode(plan.status) != QcCheckPlanStatus.IMPROVING) {
			throw BizException.conflict("仅整改中可删除问题")
		}
		val record = planRepo.findRecordByPlanId(planId)
			?: throw BizException.badRequest("检查记录不存在")
		val issue = planRepo.findIssueById(issueId)
			?: throw BizException.badRequest("问题不存在")
		if (issue.recordId != record.id) {
			throw BizException.badRequest("问题不属于该计划")
		}
		if (issue.status != WorkStatus.PENDING) {
			throw BizException.conflict("仅待整改问题可删除")
		}
		planRepo.deleteIssuesNotIn(record.id, planRepo.listIssues(record.id).map { it.id }.filter { it != issueId })
	}

	@Transactional
	fun assignIssue(user: LoginUser, planId: Long, issueId: Long, request: AssignQcCheckIssueRequest) {
		val plan = access.requirePlan(planId)
		access.assertReadable(user, plan)
		if (QcCheckPlanStatus.fromCode(plan.status) != QcCheckPlanStatus.IMPROVING) {
			throw BizException.conflict("仅整改中可指派责任人")
		}
		val record = planRepo.findRecordByPlanId(planId)
			?: throw BizException.badRequest("检查记录不存在")
		val issue = planRepo.findIssueById(issueId)
			?: throw BizException.badRequest("问题不存在")
		if (issue.recordId != record.id) {
			throw BizException.badRequest("问题不属于该计划")
		}
		if (issue.status != WorkStatus.PENDING) {
			throw BizException.conflict("问题已完成，不可再指派")
		}
		val ownerEmpNo = request.ownerEmpNo.trim()
		val ownerName = request.ownerName.trim()
		if (ownerEmpNo.isEmpty() || ownerName.isEmpty()) {
			throw BizException.badRequest("请选择责任人")
		}
		val actor = AuditActor.of(user)
		// 已有交证进度则保留 evidence_forms，避免指派时冲掉病区已填内容
		val evidenceForms = resolveIssueEvidenceForms(issue.evidenceForms, request.evidenceReqs)
		planRepo.assignIssue(
			id = issueId,
			ownerEmpNo = ownerEmpNo,
			ownerName = ownerName,
			dueDate = QcCheckDates.parseOptionalDate(request.dueDate),
			cureNo = request.cureNo?.trim()?.ifBlank { null },
			evidenceForms = evidenceForms,
			actor = actor,
		)
	}

	fun listMyOpenIssues(user: LoginUser): List<QcCheckIssueTodoVo> {
		val deptCache = HashMap<String, String?>()
		return planRepo.listOpenByOwner(user.empNo).map { voMapper.toTodoVo(it, deptCache) }
	}

	/** 护理端检查整改台账：本人名下问题，可按状态筛选。 */
	fun listMyIssues(user: LoginUser, status: String?): List<QcCheckIssueTodoVo> {
		// 结论码筛选：-1 待整改 / 1 已完成 / 2 已取消；空=全部
		val statusCode = status?.trim()?.takeIf { it.isNotEmpty() }?.let {
			WorkStatus.parse(it) ?: throw BizException.badRequest("状态不正确")
		}
		val deptCache = HashMap<String, String?>()
		return planRepo.listByOwner(user.empNo, statusCode).map { voMapper.toTodoVo(it, deptCache) }
	}

	/** 护理端自查条目：计划执行人，执行中草稿记录上挂证据的自查项。 */
	fun listMySelfItems(user: LoginUser): List<QcCheckItemTodoVo> {
		val deptCache = HashMap<String, String?>()
		return planRepo.listSelfItemsByAssignee(user.empNo).map { voMapper.toSelfItemTodoVo(it, deptCache) }
	}

	/** 护理端检查整改详情：责任人可看问题、证据与同次检查打分。 */
	fun getMyIssue(user: LoginUser, issueId: Long): QcCheckIssueDetailVo {
		val issue = planRepo.findIssueById(issueId)
			?: throw BizException.badRequest("问题不存在")
		val isOwner = issue.ownerEmpNo?.equals(user.empNo, ignoreCase = true) == true
		if (!isOwner && !user.reserved) {
			throw BizException.forbidden("只能查看指派给自己的整改")
		}
		val record = planRepo.findRecordById(issue.recordId)
			?: throw BizException.badRequest("检查记录不存在")
		val plan = planRepo.findById(record.planId)
			?: throw BizException.badRequest("检查计划不存在")
		val recordVo = voMapper.toRecordVo(record)
		val sev = QcCheckIssueSeverity.fromCode(issue.severity)
		val pst = QcCheckPlanStatus.fromCode(plan.status)
		val fu = QcCheckIssueFollowupResult.fromCode(issue.followupResult)
		val deptCache = HashMap<String, String?>()
		return QcCheckIssueDetailVo(
			id = issue.id,
			planId = plan.id,
			planNo = plan.planNo,
			planTitle = plan.title,
			planStatus = plan.status,
			planStatusLabel = pst?.label ?: plan.status,
			recordId = issue.recordId,
			itemId = issue.itemId,
			itemContent = issue.itemContent,
			description = issue.description,
			severity = issue.severity,
			severityLabel = sev?.label ?: issue.severity,
			ownerEmpNo = issue.ownerEmpNo,
			ownerName = issue.ownerName,
			dueDate = issue.dueDate,
			cureNo = issue.cureNo,
			evidenceForms = QcCheckEvidence.toEvidenceFormVos(issue.evidenceForms, objectMapper),
			status = issue.status,
			statusLabel = QcWorkStatuses.issueLabel(issue.status),
			wardCode = plan.wardCode,
			wardName = access.resolveDeptName(plan.wardCode, deptCache),
			doneNote = issue.doneNote,
			doneAt = QcCheckDates.formatInstant(issue.doneAt),
			followupResult = issue.followupResult,
			followupResultLabel = fu?.label,
			followupNote = issue.followupNote,
			followupEmpNo = issue.followupEmpNo,
			followupName = issue.followupName,
			followupAt = QcCheckDates.formatInstant(issue.followupAt),
			scoreGot = recordVo.scoreGot,
			scoreMax = recordVo.scoreMax,
			passRate = recordVo.passRate,
			scores = recordVo.scores,
		)
	}

	fun listPendingOpenIssues(user: LoginUser): List<QcCheckIssueTodoVo> {
		val deptCache = HashMap<String, String?>()
		return planRepo.listOpenInScope(
			wardCodes = user.dataScope.wards,
			deptCodes = user.dataScope.depts,
			scopeAll = user.dataScope.all || user.reserved,
		).map { voMapper.toTodoVo(it, deptCache) }
	}

	@Transactional
	fun completeMyIssue(user: LoginUser, issueId: Long, request: CompleteQcCheckIssueRequest) {
		val issue = planRepo.findIssueById(issueId)
			?: throw BizException.badRequest("问题不存在")
		val isOwner = issue.ownerEmpNo?.equals(user.empNo, ignoreCase = true) == true
		if (!isOwner && !user.reserved) {
			throw BizException.forbidden("只能完成指派给自己的整改")
		}
		markIssueDone(issue, request, AuditActor.of(user))
	}

	/** 护理端完成自查条目证据。仅 SELF。 */
	@Transactional
	fun completeMyItem(user: LoginUser, scoreId: Long, request: CompleteQcCheckItemRequest) {
		val score = planRepo.findScoreById(scoreId)
			?: throw BizException.badRequest("条目得分不存在")
		val record = planRepo.findRecordById(score.recordId)
			?: throw BizException.badRequest("检查记录不存在")
		val plan = access.requirePlan(record.planId)
		requireScoreItemRole(score.itemId, QcChecklistItemRole.SELF, "仅自查项可由病区交证")
		val isAssignee = plan.assigneeEmpNo?.equals(user.empNo, ignoreCase = true) == true
		if (!isAssignee && !user.reserved) {
			throw BizException.forbidden("只能完成本病区计划执行人的自查任务")
		}
		if (QcCheckPlanStatus.fromCode(plan.status) != QcCheckPlanStatus.IN_PROGRESS) {
			throw BizException.conflict("仅执行中可提交自查证据")
		}
		if (QcCheckRecordStatus.fromCode(record.status) != QcCheckRecordStatus.DRAFT) {
			throw BizException.conflict("检查已提交，不可再改自查证据")
		}
		val dataJson = request.evidenceData?.let { objectMapper.writeValueAsString(it) }
		itemProgress.submitEvidence(score, request.evidenceKey, dataJson, AuditActor.of(user))
		try {
			realtime.checkChanged(
				wardCode = plan.wardCode,
				op = "SELF_EVIDENCE",
				planId = plan.id,
				planNo = plan.planNo,
				issueId = null,
				ownerEmpNo = plan.assigneeEmpNo,
			)
		} catch (_: Exception) {
			// ignore
		}
	}

	/**
	 * 质控端交条目证据（检查项现场交证）。仅 INSPECT；自查证据不可由此改写。
	 */
	@Transactional
	fun saveScoreEvidence(
		user: LoginUser,
		planId: Long,
		scoreId: Long,
		request: CompleteQcCheckItemRequest,
	) {
		val plan = access.requirePlan(planId)
		access.assertReadable(user, plan)
		if (QcCheckPlanStatus.fromCode(plan.status) != QcCheckPlanStatus.IN_PROGRESS) {
			throw BizException.conflict("仅执行中可交条目证据")
		}
		val score = planRepo.findScoreById(scoreId)
			?: throw BizException.badRequest("条目得分不存在")
		val record = planRepo.findRecordById(score.recordId)
			?: throw BizException.badRequest("检查记录不存在")
		if (record.planId != planId) {
			throw BizException.badRequest("条目不属于该计划")
		}
		if (QcCheckRecordStatus.fromCode(record.status) != QcCheckRecordStatus.DRAFT) {
			throw BizException.conflict("检查已提交，不可再改证据")
		}
		requireScoreItemRole(score.itemId, QcChecklistItemRole.INSPECT, "自查项证据由病区任务交证，质控端不可改写")
		val dataJson = request.evidenceData?.let { objectMapper.writeValueAsString(it) }
		itemProgress.submitEvidence(score, request.evidenceKey, dataJson, AuditActor.of(user))
	}

	@Transactional
	fun completeIssue(user: LoginUser, planId: Long, issueId: Long, request: CompleteQcCheckIssueRequest) {
		val plan = access.requirePlan(planId)
		access.assertReadable(user, plan)
		val issue = planRepo.findIssueById(issueId)
			?: throw BizException.badRequest("问题不存在")
		val record = planRepo.findRecordByPlanId(planId)
			?: throw BizException.badRequest("检查记录不存在")
		if (issue.recordId != record.id) {
			throw BizException.badRequest("问题不属于该计划")
		}
		markIssueDone(issue, request, AuditActor.of(user))
	}

	/** 整改效果追踪：有效可关；无效须填原因并打回责任人改证。 */
	@Transactional
	fun followupIssue(user: LoginUser, planId: Long, issueId: Long, request: FollowupQcCheckIssueRequest) {
		val plan = access.requirePlan(planId)
		access.assertReadable(user, plan)
		if (QcCheckPlanStatus.fromCode(plan.status) != QcCheckPlanStatus.IMPROVING) {
			throw BizException.conflict("当前状态不可填写追踪")
		}
		val record = planRepo.findRecordByPlanId(planId)
			?: throw BizException.badRequest("检查记录不存在")
		val issue = planRepo.findIssueById(issueId)
			?: throw BizException.badRequest("问题不存在")
		if (issue.recordId != record.id) {
			throw BizException.badRequest("问题不属于该计划")
		}
		if (issue.status != WorkStatus.DONE) {
			throw BizException.conflict("请先完成整改再追踪")
		}
		val result = QcCheckIssueFollowupResult.fromCode(request.result)
			?: throw BizException.badRequest("追踪结论不正确")
		val actor = AuditActor.of(user)
		val note = request.note?.trim()?.ifBlank { null }
		val returned = result == QcCheckIssueFollowupResult.INEFFECTIVE
		if (returned && note == null) {
			throw BizException.badRequest("请填写打回原因")
		}
		planRepo.saveIssueFollowup(
			id = issueId,
			result = result.code,
			note = note,
			actor = actor,
		)
		if (!returned) return
		planRepo.reopenIssue(issueId, actor)
		val forms = EvidenceForms.markDraft(EvidenceForms.read(issue.evidenceForms, objectMapper), objectMapper)
		planRepo.saveIssueEvidenceForms(issueId, EvidenceForms.write(forms, objectMapper), actor)
		try {
			realtime.checkChanged(
				wardCode = plan.wardCode,
				op = "ISSUE_RETURN",
				planId = plan.id,
				planNo = plan.planNo,
				issueId = issue.id,
				ownerEmpNo = issue.ownerEmpNo,
			)
		} catch (_: Exception) {
			// ignore
		}
	}

	private fun markIssueDone(
		issue: QcCheckPlanJdbcRepository.IssueRow,
		request: CompleteQcCheckIssueRequest,
		actor: AuditActor,
	) {
		val rec = planRepo.findRecordById(issue.recordId)
			?: throw BizException.badRequest("检查记录不存在")
		val plan = access.requirePlan(rec.planId)
		if (QcCheckPlanStatus.fromCode(plan.status) != QcCheckPlanStatus.IMPROVING) {
			throw BizException.conflict("当前计划状态不可完成整改")
		}
		if (issue.status != WorkStatus.PENDING) {
			throw BizException.conflict("问题已完成")
		}
		val note = request.doneNote?.trim()?.ifBlank { null }
		val dataJson = request.evidenceData?.let { objectMapper.writeValueAsString(it) }
		issueProgress.submitEvidence(issue, request.evidenceKey, dataJson, actor, note)
		val after = planRepo.findIssueById(issue.id)
		if (after?.status == WorkStatus.DONE) {
			try {
				realtime.checkChanged(
					wardCode = plan.wardCode,
					op = "ISSUE_DONE",
					planId = plan.id,
					planNo = plan.planNo,
					issueId = issue.id,
					ownerEmpNo = issue.ownerEmpNo,
				)
			} catch (_: Exception) {
				// ignore
			}
		}
	}

	private fun insertOneIssue(
		recordId: Long,
		items: Map<Long, QcChecklistJdbcRepository.ItemRow>,
		issue: SaveQcCheckIssueRequest,
		actor: AuditActor,
	): Long {
		val desc = issue.description.trim()
		if (desc.isEmpty()) throw BizException.badRequest("问题描述不能为空")
		val sev = QcCheckIssueSeverity.fromCode(issue.severity)
			?: throw BizException.badRequest("问题严重程度不正确")
		val item = issue.itemId?.let {
			items[it] ?: throw BizException.badRequest("问题关联条目不存在")
		}
		val ownerEmpNo = issue.ownerEmpNo?.trim()?.ifBlank { null }
		val ownerName = issue.ownerName?.trim()?.ifBlank { null }
		val dueDate = QcCheckDates.parseOptionalDate(issue.dueDate)
		val cureNo = issue.cureNo?.trim()?.ifBlank { null }
		val evidenceForms = resolveIssueEvidenceForms(null, issue.evidenceReqs)
		return planRepo.insertIssue(
			recordId, item?.id, item?.content, desc, sev.code,
			ownerEmpNo, ownerName, dueDate, cureNo,
			evidenceForms, actor,
		)
	}

	/**
	 * 问题证据模板：已有填写/已完成进度 → 原样保留；
	 * 否则按 reqs（空则默认）重新编码。
	 */
	private fun resolveIssueEvidenceForms(
		existingRaw: String?,
		reqs: List<AdverseEvidenceReqItem>?,
	): String? {
		val existing = EvidenceForms.read(existingRaw, objectMapper)
		val hasProgress = existing.any {
			it.status == EvidenceForms.STATUS_DONE ||
				it.status == EvidenceForms.STATUS_DRAFT ||
				!it.data.isNullOrBlank()
		}
		if (hasProgress) return existingRaw
		val list = reqs.orEmpty()
		return if (list.isNotEmpty()) {
			QcCheckEvidence.encodeEvidence(list, objectMapper)
		} else {
			existingRaw ?: QcCheckEvidence.encodeEvidence(QcCheckEvidence.defaultEvidenceReqs(), objectMapper)
		}
	}

	private fun requireScoreItemRole(itemId: Long, expected: QcChecklistItemRole, message: String) {
		val item = checklistRepo.findItemById(itemId)
			?: throw BizException.badRequest("检查条目不存在")
		val role = QcChecklistItemRole.fromCode(item.itemRole) ?: QcChecklistItemRole.INSPECT
		if (role != expected) throw BizException.badRequest(message)
	}
}