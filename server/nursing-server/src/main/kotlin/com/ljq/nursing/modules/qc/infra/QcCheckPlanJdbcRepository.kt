package com.ljq.nursing.modules.qc.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.qc.infra.check.QcCheckIssueRepository
import com.ljq.nursing.modules.qc.infra.check.QcCheckPlanReader
import com.ljq.nursing.modules.qc.infra.check.QcCheckScoreRepository
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.LocalDate

/**
 * 检查计划仓储门面：SQL 已拆分至 infra/check 三个仓储，本类保留行契约（共享 data class）
 * 与原公开签名做委托，Service 零改动。
 */
@Repository
class QcCheckPlanJdbcRepository(
	private val plans: QcCheckPlanReader,
	private val scores: QcCheckScoreRepository,
	private val issues: QcCheckIssueRepository,
) {
	data class PlanRow(
		val id: Long,
		val planNo: String,
		val batchNo: String?,
		val checklistId: Long,
		val title: String,
		val wardCode: String?,
		val deptCode: String?,
		val plannedDate: LocalDate,
		val assigneeEmpNo: String?,
		val assigneeName: String?,
		val status: String,
		val remark: String?,
		val createTime: Instant?,
		val updateTime: Instant?,
	)

	data class RecordRow(
		val id: Long,
		val planId: Long,
		val checklistId: Long,
		val status: String,
		val scoreGot: Int,
		val scoreMax: Int,
		val summary: String?,
		val checkerEmpNo: String?,
		val checkerName: String?,
		val checkedAt: Instant?,
	)

	data class ScoreRow(
		val id: Long,
		val recordId: Long,
		val itemId: Long,
		val result: String?,
		val score: Int,
		val remark: String?,
		val evidenceForms: String? = null,
	)

	data class IssueRow(
		val id: Long,
		val recordId: Long,
		val itemId: Long?,
		val itemContent: String?,
		val description: String,
		val severity: String,
		val ownerEmpNo: String?,
		val ownerName: String?,
		val dueDate: LocalDate?,
		val cureNo: String?,
		val evidenceForms: String? = null,
		/** 结论码（[com.ljq.nursing.modules.qc.domain.QcWorkStatuses]）：-1 待整改 / 1 已完成 / 2 已取消。 */
		val status: Int,
		val doneNote: String?,
		val doneAt: Instant?,
		val followupResult: String? = null,
		val followupNote: String? = null,
		val followupEmpNo: String? = null,
		val followupName: String? = null,
		val followupAt: Instant? = null,
	)

	/** 待办列表联表行。 */
	data class IssueTodoRow(
		val issue: IssueRow,
		val planId: Long,
		val planNo: String,
		val planTitle: String,
		val planStatus: String,
		val wardCode: String?,
	)

	/** 护理端自查条目待办联表行（执行人 = 计划 assignee）。 */
	data class SelfItemTodoRow(
		val score: ScoreRow,
		val itemContent: String,
		val itemSortOrder: Int,
		val planId: Long,
		val planNo: String,
		val planTitle: String,
		val planStatus: String,
		val wardCode: String?,
	)

	fun nextPlanNo(now: Instant = Instant.now()): String = plans.nextPlanNo(now)

	/** 同批下发多病区共享。 */
	fun nextBatchNo(now: Instant = Instant.now()): String = plans.nextBatchNo(now)

	fun list(
		status: String?,
		wardCodes: Collection<String>?,
		deptCodes: Collection<String>?,
		scopeAll: Boolean,
	): List<PlanRow> = plans.list(status, wardCodes, deptCodes, scopeAll)

	fun findById(id: Long): PlanRow? = plans.findById(id)

	/** 同一检查组（批次号）下的全部计划，按 id 升序。 */
	fun listByBatchNo(batchNo: String): List<PlanRow> = plans.listByBatchNo(batchNo)

	fun insert(
		planNo: String,
		batchNo: String?,
		checklistId: Long,
		title: String,
		wardCode: String?,
		deptCode: String?,
		plannedDate: LocalDate,
		assigneeEmpNo: String?,
		assigneeName: String?,
		status: String,
		remark: String?,
		actor: AuditActor,
	): Long = plans.insert(
		planNo, batchNo, checklistId, title, wardCode, deptCode, plannedDate,
		assigneeEmpNo, assigneeName, status, remark, actor,
	)

	fun updateMeta(
		id: Long,
		checklistId: Long,
		title: String,
		wardCode: String?,
		deptCode: String?,
		plannedDate: LocalDate,
		assigneeEmpNo: String?,
		assigneeName: String?,
		remark: String?,
		actor: AuditActor,
	) = plans.updateMeta(id, checklistId, title, wardCode, deptCode, plannedDate, assigneeEmpNo, assigneeName, remark, actor)

	fun updateStatus(id: Long, status: String, actor: AuditActor) = plans.updateStatus(id, status, actor)

	fun findRecordByPlanId(planId: Long): RecordRow? = plans.findRecordByPlanId(planId)

	fun findRecordsByPlanIds(planIds: Collection<Long>): List<RecordRow> = plans.findRecordsByPlanIds(planIds)

	fun findRecordById(id: Long): RecordRow? = plans.findRecordById(id)

	fun insertRecord(
		planId: Long,
		checklistId: Long,
		status: String,
		actor: AuditActor,
	): Long = plans.insertRecord(planId, checklistId, status, actor)

	fun updateRecordDraft(
		id: Long,
		summary: String?,
		scoreGot: Int,
		scoreMax: Int,
		actor: AuditActor,
	) = plans.updateRecordDraft(id, summary, scoreGot, scoreMax, actor)

	fun submitRecord(
		id: Long,
		summary: String?,
		scoreGot: Int,
		scoreMax: Int,
		checkerEmpNo: String,
		checkerName: String,
		actor: AuditActor,
	) = plans.submitRecord(id, summary, scoreGot, scoreMax, checkerEmpNo, checkerName, actor)

	fun listScores(recordId: Long): List<ScoreRow> = scores.listScores(recordId)

	fun listScoresByRecordIds(recordIds: Collection<Long>): List<ScoreRow> = scores.listScoresByRecordIds(recordIds)

	fun findScoreById(id: Long): ScoreRow? = scores.findScoreById(id)

	fun insertScore(recordId: Long, itemId: Long, evidenceForms: String?, actor: AuditActor): Long =
		scores.insertScore(recordId, itemId, evidenceForms, actor)

	fun updateScore(
		recordId: Long,
		itemId: Long,
		result: String?,
		score: Int,
		remark: String?,
		evidenceForms: String?,
		actor: AuditActor,
	) = scores.updateScore(recordId, itemId, result, score, remark, evidenceForms, actor)

	fun saveScoreEvidenceForms(id: Long, evidenceForms: String?, actor: AuditActor) =
		scores.saveScoreEvidenceForms(id, evidenceForms, actor)

	fun listIssues(recordId: Long): List<IssueRow> = issues.listIssues(recordId)

	fun listIssuesByRecordIds(recordIds: Collection<Long>): List<IssueRow> = issues.listIssuesByRecordIds(recordIds)

	fun findIssueById(id: Long): IssueRow? = issues.findIssueById(id)

	fun countOpenByRecord(recordId: Long): Int = issues.countOpenByRecord(recordId)

	fun countMissingFollowupByRecord(recordId: Long): Int = issues.countMissingFollowupByRecord(recordId)

	/**
	 * 护理端自查待办：计划执行人本人、执行中、记录草稿、自查项且挂了证据表。
	 * 含已交齐证据的条目（可回看），直至检查提交。
	 */
	fun listSelfItemsByAssignee(assigneeEmpNo: String): List<SelfItemTodoRow> = issues.listSelfItemsByAssignee(assigneeEmpNo)

	fun listOpenByOwner(ownerEmpNo: String): List<IssueTodoRow> = issues.listOpenByOwner(ownerEmpNo)

	/** 护理端「检查整改」台账：本人名下问题（可按问题状态筛），含已完成。 */
	fun listByOwner(ownerEmpNo: String, status: Int?): List<IssueTodoRow> = issues.listByOwner(ownerEmpNo, status)

	fun listOpenInScope(
		wardCodes: Collection<String>?,
		deptCodes: Collection<String>?,
		scopeAll: Boolean,
	): List<IssueTodoRow> = issues.listOpenInScope(wardCodes, deptCodes, scopeAll)

	fun deleteIssuesNotIn(recordId: Long, keepIds: Collection<Long>): List<Long> = issues.deleteIssuesNotIn(recordId, keepIds)

	fun insertIssue(
		recordId: Long,
		itemId: Long?,
		itemContent: String?,
		description: String,
		severity: String,
		ownerEmpNo: String?,
		ownerName: String?,
		dueDate: LocalDate?,
		cureNo: String?,
		evidenceForms: String?,
		actor: AuditActor,
	): Long = issues.insertIssue(
		recordId, itemId, itemContent, description, severity,
		ownerEmpNo, ownerName, dueDate, cureNo, evidenceForms, actor,
	)

	fun updateIssue(
		id: Long,
		itemId: Long?,
		itemContent: String?,
		description: String,
		severity: String,
		ownerEmpNo: String?,
		ownerName: String?,
		dueDate: LocalDate?,
		cureNo: String?,
		evidenceForms: String?,
		actor: AuditActor,
	) = issues.updateIssue(
		id, itemId, itemContent, description, severity,
		ownerEmpNo, ownerName, dueDate, cureNo, evidenceForms, actor,
	)

	fun assignIssue(
		id: Long,
		ownerEmpNo: String,
		ownerName: String,
		dueDate: LocalDate?,
		cureNo: String?,
		evidenceForms: String?,
		actor: AuditActor,
	) = issues.assignIssue(id, ownerEmpNo, ownerName, dueDate, cureNo, evidenceForms, actor)

	fun saveIssueEvidenceForms(id: Long, evidenceForms: String?, actor: AuditActor) =
		issues.saveIssueEvidenceForms(id, evidenceForms, actor)

	fun markIssueDone(id: Long, doneNote: String?, actor: AuditActor) = issues.markIssueDone(id, doneNote, actor)

	/** 无效打回：回到未完成，保留打回结论与原因，证据内容不删。 */
	fun reopenIssue(id: Long, actor: AuditActor) = issues.reopenIssue(id, actor)

	fun saveIssueFollowup(
		id: Long,
		result: String,
		note: String?,
		actor: AuditActor,
	) = issues.saveIssueFollowup(id, result, note, actor)
}