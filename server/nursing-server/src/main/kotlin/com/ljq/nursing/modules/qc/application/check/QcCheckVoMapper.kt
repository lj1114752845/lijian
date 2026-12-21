package com.ljq.nursing.modules.qc.application.check

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.modules.qc.api.dto.QcCheckIssueTodoVo
import com.ljq.nursing.modules.qc.api.dto.QcCheckIssueVo
import com.ljq.nursing.modules.qc.api.dto.QcCheckItemTodoVo
import com.ljq.nursing.modules.qc.api.dto.QcCheckPlanVo
import com.ljq.nursing.modules.qc.api.dto.QcCheckRecordVo
import com.ljq.nursing.modules.qc.api.dto.QcCheckScoreVo
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.qc.domain.QcCheckIssueFollowupResult
import com.ljq.nursing.modules.qc.domain.QcCheckIssueSeverity
import com.ljq.nursing.modules.qc.domain.QcWorkStatuses
import com.ljq.nursing.modules.qc.domain.QcCheckPlanStatus
import com.ljq.nursing.modules.qc.domain.QcCheckRecordStatus
import com.ljq.nursing.modules.qc.domain.QcCheckScoreResult
import com.ljq.nursing.modules.qc.domain.QcChecklistItemRole
import com.ljq.nursing.modules.qc.infra.QcCheckPlanJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcChecklistJdbcRepository
import com.ljq.nursing.modules.care.application.EvidenceForms
import org.springframework.stereotype.Component

/** 检查计划/记录/问题/待办 VO 映射（跨子服务共享，避免服务间循环依赖）。 */
@Component
class QcCheckVoMapper(
	private val checklistRepo: QcChecklistJdbcRepository,
	private val planRepo: QcCheckPlanJdbcRepository,
	private val access: QcCheckAccess,
	private val objectMapper: ObjectMapper,
) {
	fun toPlanVo(
		row: QcCheckPlanJdbcRepository.PlanRow,
		deptCache: MutableMap<String, String?>,
		includeRecord: Boolean,
	): QcCheckPlanVo = toPlanVos(listOf(row), deptCache, includeRecord).single()

	/** 列表批量映射：模板、记录、条目、评分、问题均只查询一次，映射阶段不再访问仓储。 */
	fun toPlanVos(
		rows: List<QcCheckPlanJdbcRepository.PlanRow>,
		deptCache: MutableMap<String, String?>,
		includeRecord: Boolean,
	): List<QcCheckPlanVo> {
		if (rows.isEmpty()) return emptyList()
		val checklists = checklistRepo.findByIds(rows.map { it.checklistId }.distinct()).associateBy { it.id }
		val recordsByPlan = if (includeRecord) {
			planRepo.findRecordsByPlanIds(rows.map { it.id }.distinct()).associateBy { it.planId }
		} else {
			emptyMap()
		}
		val itemsByChecklist = if (includeRecord) {
			checklistRepo.listItemsByChecklistIds(recordsByPlan.values.map { it.checklistId }.distinct())
				.groupBy { it.checklistId }
		} else {
			emptyMap()
		}
		val scoresByRecord = if (includeRecord) {
			planRepo.listScoresByRecordIds(recordsByPlan.values.map { it.id }.distinct()).groupBy { it.recordId }
		} else {
			emptyMap()
		}
		val issuesByRecord = if (includeRecord) {
			planRepo.listIssuesByRecordIds(recordsByPlan.values.map { it.id }.distinct()).groupBy { it.recordId }
		} else {
			emptyMap()
		}
		return rows.map { row ->
			val record = recordsByPlan[row.id]?.let {
				toRecordVo(
					it,
					itemsByChecklist[it.checklistId].orEmpty().associateBy { item -> item.id },
					scoresByRecord[it.id].orEmpty(),
					issuesByRecord[it.id].orEmpty(),
				)
			}
			toPlanVo(row, checklists[row.checklistId], record, deptCache)
		}
	}

	private fun toPlanVo(
		row: QcCheckPlanJdbcRepository.PlanRow,
		checklist: QcChecklistJdbcRepository.ChecklistRow?,
		record: QcCheckRecordVo?,
		deptCache: MutableMap<String, String?>,
	): QcCheckPlanVo {
		val st = QcCheckPlanStatus.fromCode(row.status)
		return QcCheckPlanVo(
			id = row.id,
			planNo = row.planNo,
			batchNo = row.batchNo,
			checklistId = row.checklistId,
			checklistCode = checklist?.code,
			checklistName = checklist?.name,
			title = row.title,
			wardCode = row.wardCode,
			wardName = access.resolveDeptName(row.wardCode, deptCache),
			deptCode = row.deptCode,
			deptName = access.resolveDeptName(row.deptCode, deptCache),
			plannedDate = QcCheckDates.formatDate(row.plannedDate),
			assigneeEmpNo = row.assigneeEmpNo,
			assigneeName = row.assigneeName,
			status = row.status,
			statusLabel = st?.label ?: row.status,
			remark = row.remark,
			createTime = QcCheckDates.formatInstant(row.createTime),
			updateTime = QcCheckDates.formatInstant(row.updateTime),
			record = record,
		)
	}

	fun toRecordVo(row: QcCheckPlanJdbcRepository.RecordRow): QcCheckRecordVo = toRecordVo(
		row,
		checklistRepo.listItems(row.checklistId).associateBy { it.id },
		planRepo.listScores(row.id),
		planRepo.listIssues(row.id),
	)

	private fun toRecordVo(
		row: QcCheckPlanJdbcRepository.RecordRow,
		items: Map<Long, QcChecklistJdbcRepository.ItemRow>,
		scores: List<QcCheckPlanJdbcRepository.ScoreRow>,
		issues: List<QcCheckPlanJdbcRepository.IssueRow>,
	): QcCheckRecordVo {
		val st = QcCheckRecordStatus.fromCode(row.status)
		val scoreVos = scores.map { s ->
			val item = items[s.itemId]
			val result = QcCheckScoreResult.fromCode(s.result)
			val role = QcChecklistItemRole.fromCode(item?.itemRole ?: "INSPECT")
			QcCheckScoreVo(
				id = s.id,
				recordId = s.recordId,
				itemId = s.itemId,
				itemContent = item?.content ?: "",
				itemRole = item?.itemRole ?: QcChecklistItemRole.INSPECT.code,
				itemRoleLabel = role?.label ?: QcChecklistItemRole.INSPECT.label,
				maxScore = item?.maxScore ?: 0,
				required = item?.required ?: false,
				sortOrder = item?.sortOrder ?: 0,
				result = s.result,
				resultLabel = result?.label,
				score = s.score,
				remark = s.remark,
				evidenceForms = QcCheckEvidence.toEvidenceFormVos(s.evidenceForms, objectMapper),
			)
		}.sortedWith(compareBy({ it.sortOrder }, { it.itemId }))
		val issueVos = issues.map { toIssueVo(it) }
		val passRate = if (row.scoreMax > 0) {
			(row.scoreGot.toDouble() / row.scoreMax.toDouble() * 1000).toInt() / 10.0
		} else {
			null
		}
		return QcCheckRecordVo(
			id = row.id,
			planId = row.planId,
			checklistId = row.checklistId,
			status = row.status,
			statusLabel = st?.label ?: row.status,
			scoreGot = row.scoreGot,
			scoreMax = row.scoreMax,
			passRate = passRate,
			summary = row.summary,
			checkerEmpNo = row.checkerEmpNo,
			checkerName = row.checkerName,
			checkedAt = QcCheckDates.formatInstant(row.checkedAt),
			scores = scoreVos,
			issues = issueVos,
		)
	}

	fun toIssueVo(i: QcCheckPlanJdbcRepository.IssueRow): QcCheckIssueVo {
		val sev = QcCheckIssueSeverity.fromCode(i.severity)
		val fu = QcCheckIssueFollowupResult.fromCode(i.followupResult)
		return QcCheckIssueVo(
			id = i.id,
			recordId = i.recordId,
			itemId = i.itemId,
			itemContent = i.itemContent,
			description = i.description,
			severity = i.severity,
			severityLabel = sev?.label ?: i.severity,
			ownerEmpNo = i.ownerEmpNo,
			ownerName = i.ownerName,
			dueDate = i.dueDate,
			cureNo = i.cureNo,
			evidenceForms = QcCheckEvidence.toEvidenceFormVos(i.evidenceForms, objectMapper),
			status = i.status,
			statusLabel = QcWorkStatuses.issueLabel(i.status),
			doneNote = i.doneNote,
			doneAt = QcCheckDates.formatInstant(i.doneAt),
			followupResult = i.followupResult,
			followupResultLabel = fu?.label,
			followupNote = i.followupNote,
			followupEmpNo = i.followupEmpNo,
			followupName = i.followupName,
			followupAt = QcCheckDates.formatInstant(i.followupAt),
		)
	}

	fun toSelfItemTodoVo(
		row: QcCheckPlanJdbcRepository.SelfItemTodoRow,
		deptCache: MutableMap<String, String?>,
	): QcCheckItemTodoVo {
		val forms = EvidenceForms.read(row.score.evidenceForms, objectMapper)
		// 有证据表才算交齐；空表不能当 DONE（ready([]) 在 Kotlin 为 true）
		val done = forms.isNotEmpty() && EvidenceForms.ready(forms)
		val pst = QcCheckPlanStatus.fromCode(row.planStatus)
		return QcCheckItemTodoVo(
			id = row.score.id,
			planId = row.planId,
			planNo = row.planNo,
			planTitle = row.planTitle,
			planStatus = row.planStatus,
			planStatusLabel = pst?.label ?: row.planStatus,
			recordId = row.score.recordId,
			itemId = row.score.itemId,
			itemContent = row.itemContent,
			evidenceForms = QcCheckEvidence.toEvidenceFormVos(row.score.evidenceForms, objectMapper),
			// 自查条目「证据交没交」用同一套结论码：-1 待交证 / 1 已交证
			status = if (done) WorkStatus.DONE else WorkStatus.PENDING,
			statusLabel = QcWorkStatuses.evidenceLabel(if (done) WorkStatus.DONE else WorkStatus.PENDING),
			wardCode = row.wardCode,
			wardName = access.resolveDeptName(row.wardCode, deptCache),
		)
	}

	fun toTodoVo(
		row: QcCheckPlanJdbcRepository.IssueTodoRow,
		deptCache: MutableMap<String, String?>,
	): QcCheckIssueTodoVo {
		val issue = row.issue
		val sev = QcCheckIssueSeverity.fromCode(issue.severity)
		val pst = QcCheckPlanStatus.fromCode(row.planStatus)
		val fu = QcCheckIssueFollowupResult.fromCode(issue.followupResult)
		return QcCheckIssueTodoVo(
			id = issue.id,
			planId = row.planId,
			planNo = row.planNo,
			planTitle = row.planTitle,
			planStatus = row.planStatus,
			planStatusLabel = pst?.label ?: row.planStatus,
			recordId = issue.recordId,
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
			wardCode = row.wardCode,
			wardName = access.resolveDeptName(row.wardCode, deptCache),
			doneNote = issue.doneNote,
			followupResult = issue.followupResult,
			followupResultLabel = fu?.label,
			followupNote = issue.followupNote,
		)
	}
}