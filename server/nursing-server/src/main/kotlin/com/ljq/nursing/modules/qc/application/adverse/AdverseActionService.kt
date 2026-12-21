package com.ljq.nursing.modules.qc.application.adverse

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.care.application.EvidenceForms
import com.ljq.nursing.modules.qc.api.dto.AdverseActionTodoVo
import com.ljq.nursing.modules.qc.api.dto.CompleteAdverseActionRequest
import com.ljq.nursing.modules.qc.api.dto.FollowupAdverseActionRequest
import com.ljq.nursing.modules.qc.api.dto.SaveAdverseActionRequest
import com.ljq.nursing.modules.qc.application.AdverseActionProgress
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.qc.domain.AdverseEventStatus
import com.ljq.nursing.modules.qc.domain.AdverseFollowupResult
import com.ljq.nursing.modules.qc.infra.AdverseActionJdbcRepository
import com.ljq.nursing.modules.qc.infra.AdverseEventJdbcRepository
import com.ljq.nursing.modules.user.application.UserService
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.format.DateTimeParseException

@Service
class AdverseActionService(
	private val actionRepo: AdverseActionJdbcRepository,
	private val userService: UserService,
	private val actionProgress: AdverseActionProgress,
	private val support: AdverseSupport,
	private val voMapper: AdverseVoMapper,
	private val objectMapper: ObjectMapper,
) {
	/** 责任人「质控任务」：OPEN + DONE（整改中/已结案事件均可见）。 */
	fun listMyOpenActions(user: LoginUser): List<AdverseActionTodoVo> {
		return actionRepo.listMineByOwner(user.empNo).map { voMapper.toTodoVo(it) }
	}

	/** 质控工作台：数据范围内待完成措施。 */
	fun listPendingOpenActions(user: LoginUser): List<AdverseActionTodoVo> {
		return actionRepo.listOpenInScope(
			wardCodes = user.dataScope.wards,
			deptCodes = user.dataScope.depts,
			scopeAll = user.dataScope.all || user.reserved,
		).map { voMapper.toTodoVo(it) }
	}

	/**
	 * 责任人自助完成（护理端）。
	 * 仅 owner_emp_no=本人；事件须在 IMPROVING。
	 */
	@Transactional
	fun completeMyAction(user: LoginUser, actionId: Long, request: CompleteAdverseActionRequest) {
		val action = actionRepo.findById(actionId) ?: throw BizException.badRequest("整改措施不存在")
		val isOwner = action.ownerEmpNo?.equals(user.empNo, ignoreCase = true) == true
		if (!isOwner) {
			throw BizException.forbidden("只能完成指派给自己的措施")
		}
		markActionDone(action, request, AuditActor.of(user))
	}

	@Transactional
	fun addAction(user: LoginUser, id: Long, request: SaveAdverseActionRequest): Long {
		val row = support.requireRow(id)
		support.assertReadable(user, row)
		val st = support.requireStatus(row.status)
		if (st != AdverseEventStatus.IMPROVING) {
			throw BizException.conflict("仅整改中可添加措施")
		}
		val content = request.content.trim()
		if (content.isEmpty()) throw BizException.badRequest("请填写措施内容")
		val ownerEmpNo = request.ownerEmpNo?.trim()?.ifBlank { null }
			?: throw BizException.badRequest("请选择责任人")
		val ownerName = request.ownerName?.trim()?.ifBlank { null }
			?: throw BizException.badRequest("请选择责任人")
		assertOwnerInEventWard(row, ownerEmpNo)
		val evidenceForms = voMapper.encodeEvidence(request)
		val actor = AuditActor.of(user)
		val actionId = actionRepo.insert(
			eventId = id,
			content = content,
			ownerEmpNo = ownerEmpNo,
			ownerName = ownerName,
			dueDate = parseOptionalDate(request.dueDate),
			sortOrder = request.sortOrder ?: 0,
			evidenceForms = evidenceForms,
			actor = actor,
		)
		return actionId
	}

	@Transactional
	fun updateAction(user: LoginUser, eventId: Long, actionId: Long, request: SaveAdverseActionRequest) {
		val row = support.requireRow(eventId)
		support.assertReadable(user, row)
		val st = support.requireStatus(row.status)
		if (st != AdverseEventStatus.IMPROVING) {
			throw BizException.conflict("仅整改中可修改措施")
		}
		val action = support.requireAction(actionId, eventId)
		if (action.status != WorkStatus.PENDING) {
			throw BizException.conflict("已完成的措施不可改内容，请新建措施")
		}
		val content = request.content.trim()
		if (content.isEmpty()) throw BizException.badRequest("请填写措施内容")
		val ownerEmpNo = request.ownerEmpNo?.trim()?.ifBlank { null }
		if (ownerEmpNo != null) {
			assertOwnerInEventWard(row, ownerEmpNo)
		}
		val actor = AuditActor.of(user)
		val evidenceForms = resolveActionEvidenceForms(action.evidenceForms, request)
		actionRepo.updateMeta(
			id = actionId,
			content = content,
			ownerEmpNo = ownerEmpNo,
			ownerName = request.ownerName?.trim()?.ifBlank { null },
			dueDate = parseOptionalDate(request.dueDate),
			sortOrder = request.sortOrder ?: 0,
			evidenceForms = evidenceForms,
			actor = actor,
		)
	}

	/** 措施责任人须为事件病区范围内的启用账号。 */
	private fun assertOwnerInEventWard(row: AdverseEventJdbcRepository.Row, ownerEmpNo: String) {
		val ward = row.wardCode?.trim()?.ifBlank { null }
			?: throw BizException.badRequest("事件未关联病区，无法指派责任人")
		if (!userService.empBelongsToWard(ownerEmpNo, ward)) {
			throw BizException.badRequest("责任人须为事件所在病区的账号")
		}
	}

	@Transactional
	fun deleteAction(user: LoginUser, eventId: Long, actionId: Long) {
		val row = support.requireRow(eventId)
		support.assertReadable(user, row)
		if (support.requireStatus(row.status) != AdverseEventStatus.IMPROVING) {
			throw BizException.conflict("仅整改中可删除未完成的措施")
		}
		val action = support.requireAction(actionId, eventId)
		if (action.status != WorkStatus.PENDING) {
			throw BizException.conflict("已完成的措施不可删除，请另补处理措施")
		}
		actionRepo.delete(actionId)
	}

	private fun markActionDone(
		action: AdverseActionJdbcRepository.Row,
		request: CompleteAdverseActionRequest,
		actor: AuditActor,
	) {
		val event = support.requireRow(action.eventId)
		val st = support.requireStatus(event.status)
		if (st != AdverseEventStatus.IMPROVING) {
			throw BizException.conflict("当前状态不可完成措施")
		}
		if (action.status != WorkStatus.PENDING) {
			throw BizException.conflict("措施已完成")
		}
		val evidenceData = request.evidenceData?.let { objectMapper.writeValueAsString(it) }
		actionProgress.submitEvidence(action, request.evidenceKey, evidenceData, actor)
	}

	@Transactional
	fun followupAction(user: LoginUser, eventId: Long, actionId: Long, request: FollowupAdverseActionRequest) {
		val row = support.requireRow(eventId)
		support.assertReadable(user, row)
		val st = support.requireStatus(row.status)
		if (st != AdverseEventStatus.IMPROVING) {
			throw BizException.conflict("当前状态不可填写追踪")
		}
		val action = support.requireAction(actionId, eventId)
		if (action.status != WorkStatus.DONE) {
			throw BizException.conflict("请先完成措施再追踪")
		}
		val result = AdverseFollowupResult.fromCode(request.result)
			?: throw BizException.badRequest("追踪结论不正确")
		val actor = AuditActor.of(user)
		val note = request.note?.trim()?.ifBlank { null }
		val returned = result == AdverseFollowupResult.PARTIAL || result == AdverseFollowupResult.INEFFECTIVE
		if (returned && note == null) {
			throw BizException.badRequest("请填写打回原因")
		}
		actionRepo.saveFollowup(
			id = actionId,
			result = result.code,
			note = note,
			actor = actor,
		)
		if (!returned) return
		actionRepo.reopen(actionId, actor)
		val forms = EvidenceForms.markDraft(EvidenceForms.read(action.evidenceForms, objectMapper), objectMapper)
		actionRepo.saveEvidenceForms(actionId, EvidenceForms.write(forms, objectMapper), actor)
	}

	/** 已有草稿/已交证据则原样保留，避免编辑措施时重建模板抹掉进度。 */
	private fun resolveActionEvidenceForms(existingRaw: String?, request: SaveAdverseActionRequest): String? {
		val existing = EvidenceForms.read(existingRaw, objectMapper)
		val hasProgress = existing.any {
			it.status == EvidenceForms.STATUS_DONE ||
				it.status == EvidenceForms.STATUS_DRAFT ||
				!it.data.isNullOrBlank()
		}
		if (hasProgress) return existingRaw
		return voMapper.encodeEvidence(request)
	}

	private fun parseOptionalDate(raw: String?): LocalDate? {
		val text = raw?.trim()?.ifBlank { null } ?: return null
		return try {
			LocalDate.parse(text.take(10))
		} catch (_: DateTimeParseException) {
			throw BizException.badRequest("计划完成日格式不正确，应为 yyyy-MM-dd")
		}
	}
}