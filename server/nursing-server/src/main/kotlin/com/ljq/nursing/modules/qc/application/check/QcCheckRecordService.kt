package com.ljq.nursing.modules.qc.application.check

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.care.application.EvidenceForms
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckRecordRequest
import com.ljq.nursing.modules.qc.domain.QcCheckPlanStatus
import com.ljq.nursing.modules.qc.domain.QcCheckRecordStatus
import com.ljq.nursing.modules.qc.domain.QcCheckScoreResult
import com.ljq.nursing.modules.qc.infra.QcCheckPlanJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcChecklistJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class QcCheckRecordService(
	private val checklistRepo: QcChecklistJdbcRepository,
	private val planRepo: QcCheckPlanJdbcRepository,
	private val access: QcCheckAccess,
	private val objectMapper: ObjectMapper,
) {
	@Transactional
	fun saveRecord(user: LoginUser, planId: Long, request: SaveQcCheckRecordRequest) {
		val plan = access.requirePlan(planId)
		access.assertReadable(user, plan)
		if (QcCheckPlanStatus.fromCode(plan.status) != QcCheckPlanStatus.IN_PROGRESS) {
			throw BizException.conflict("仅执行中可保存检查结果")
		}
		val record = planRepo.findRecordByPlanId(planId)
			?: throw BizException.badRequest("检查记录不存在，请先开始检查")
		if (QcCheckRecordStatus.fromCode(record.status) != QcCheckRecordStatus.DRAFT) {
			throw BizException.conflict("检查结果已提交，不可再改")
		}
		val actor = AuditActor.of(user)
		val items = checklistRepo.listItems(record.checklistId).associateBy { it.id }
		applyScores(record.id, items, request, actor)
		// 执行中只打分：不落整改问题（整改在提交后 IMPROVING 再加）
		clearDraftIssues(record.id)
		val totals = computeTotals(record.id, items)
		planRepo.updateRecordDraft(
			id = record.id,
			summary = request.summary?.trim()?.ifBlank { null },
			scoreGot = totals.first,
			scoreMax = totals.second,
			actor = actor,
		)
	}

	@Transactional
	fun submitRecord(user: LoginUser, planId: Long, request: SaveQcCheckRecordRequest) {
		val plan = access.requirePlan(planId)
		access.assertReadable(user, plan)
		if (QcCheckPlanStatus.fromCode(plan.status) != QcCheckPlanStatus.IN_PROGRESS) {
			throw BizException.conflict("仅执行中可提交检查结果")
		}
		val record = planRepo.findRecordByPlanId(planId)
			?: throw BizException.badRequest("检查记录不存在，请先开始检查")
		if (QcCheckRecordStatus.fromCode(record.status) != QcCheckRecordStatus.DRAFT) {
			throw BizException.conflict("检查结果已提交")
		}
		val actor = AuditActor.of(user)
		val items = checklistRepo.listItems(record.checklistId).associateBy { it.id }
		applyScores(record.id, items, request, actor)
		clearDraftIssues(record.id)
		val scores = planRepo.listScores(record.id).associateBy { it.itemId }
		for (item in items.values) {
			val forms = EvidenceForms.read(scores[item.id]?.evidenceForms, objectMapper)
			if (forms.isNotEmpty() && !EvidenceForms.ready(forms)) {
				throw BizException.badRequest("条目证据未交齐：${item.content}")
			}
			// 自查项：病区交证后，质控端仍须 PASS/FAIL 打分
			if (item.required && scores[item.id]?.result.isNullOrBlank()) {
				throw BizException.badRequest("必填条目尚未打分：${item.content}")
			}
		}
		val totals = computeTotals(record.id, items)
		planRepo.submitRecord(
			id = record.id,
			summary = request.summary?.trim()?.ifBlank { null },
			scoreGot = totals.first,
			scoreMax = totals.second,
			checkerEmpNo = user.empNo,
			checkerName = user.name,
			actor = actor,
		)
		// 打分提交后一律进入整改中；无问题也可随后直接完成检查
		planRepo.updateStatus(planId, QcCheckPlanStatus.IMPROVING.code, actor)
	}

	private fun applyScores(
		recordId: Long,
		items: Map<Long, QcChecklistJdbcRepository.ItemRow>,
		request: SaveQcCheckRecordRequest,
		actor: AuditActor,
	) {
		val existingScores = planRepo.listScores(recordId).associateBy { it.itemId }
		for (s in request.scores.orEmpty()) {
			val item = items[s.itemId] ?: throw BizException.badRequest("打分条目不存在")
			val result = QcCheckScoreResult.fromCode(s.result)
			if (s.result != null && s.result.isNotBlank() && result == null) {
				throw BizException.badRequest("打分结果不正确")
			}
			val score = when (result) {
				QcCheckScoreResult.PASS -> item.maxScore
				QcCheckScoreResult.FAIL -> 0
				QcCheckScoreResult.NA -> 0
				null -> 0
			}
			val evidenceForms = QcCheckEvidence.mergeScoreEvidence(existingScores[item.id]?.evidenceForms, s, objectMapper)
			planRepo.updateScore(
				recordId = recordId,
				itemId = item.id,
				result = result?.code,
				score = score,
				remark = s.remark?.trim()?.ifBlank { null },
				evidenceForms = evidenceForms,
				actor = actor,
			)
		}
	}

	/** 执行阶段清掉误落的整改草稿。 */
	private fun clearDraftIssues(recordId: Long) {
		planRepo.deleteIssuesNotIn(recordId, emptyList())
	}

	/**
	 * 满分=已评条目（PASS/FAIL）满分合计；得分=合格条目累加。
	 * NA（不适用）与空值（未打分，DDL「空=未打分」）都不进分母：
	 * 未评条目既不是合格也不是不合格，当作 0 分会压低合格率，与 NA 的处理口径不一致。
	 * 必填条目未打分在提交时已被拦截，能留空的只有非必填项。
	 */
	private fun computeTotals(
		recordId: Long,
		items: Map<Long, QcChecklistJdbcRepository.ItemRow>,
	): Pair<Int, Int> {
		val scores = planRepo.listScores(recordId)
		var got = 0
		var max = 0
		for (s in scores) {
			val item = items[s.itemId] ?: continue
			val result = QcCheckScoreResult.fromCode(s.result) ?: continue
			// NA 不计入分母，避免压低合格率
			if (result == QcCheckScoreResult.NA) continue
			max += item.maxScore
			if (result == QcCheckScoreResult.PASS) {
				got += item.maxScore
			}
		}
		return got to max
	}
}