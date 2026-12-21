package com.ljq.nursing.modules.qc.application

import com.ljq.nursing.modules.qc.api.dto.AssignQcCheckIssueRequest
import com.ljq.nursing.modules.qc.api.dto.CompleteQcCheckIssueRequest
import com.ljq.nursing.modules.qc.api.dto.CompleteQcCheckItemRequest
import com.ljq.nursing.modules.qc.api.dto.CreateQcCheckPlanRequest
import com.ljq.nursing.modules.qc.api.dto.CreateQcCheckPlanResult
import com.ljq.nursing.modules.qc.api.dto.FollowupQcCheckIssueRequest
import com.ljq.nursing.modules.qc.api.dto.QcCheckIssueDetailVo
import com.ljq.nursing.modules.qc.api.dto.QcCheckIssueTodoVo
import com.ljq.nursing.modules.qc.api.dto.QcCheckItemTodoVo
import com.ljq.nursing.modules.qc.api.dto.QcCheckPlanVo
import com.ljq.nursing.modules.qc.api.dto.QcChecklistVo
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckIssueRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckPlanRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckRecordRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcChecklistRequest
import com.ljq.nursing.modules.qc.api.dto.StartQcCheckResult
import com.ljq.nursing.modules.qc.application.check.QcCheckIssueService
import com.ljq.nursing.modules.qc.application.check.QcCheckPlanService
import com.ljq.nursing.modules.qc.application.check.QcCheckRecordService
import com.ljq.nursing.modules.qc.application.check.QcChecklistService
import com.ljq.nursing.security.web.LoginUser
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

/**
 * 质控检查门面：业务已按职责拆分至 application/check 子服务（事务随子服务 bean 生效），
 * 本类仅保留原公开签名做委托，Controller 与跨模块调用零改动。
 */
@Service
class QcCheckService @Autowired constructor(
	private val checklists: QcChecklistService,
	private val plans: QcCheckPlanService,
	private val records: QcCheckRecordService,
	private val issues: QcCheckIssueService,
) {
	fun listChecklists(enabledOnly: Boolean?): List<QcChecklistVo> = checklists.listChecklists(enabledOnly)

	fun getChecklist(id: Long): QcChecklistVo = checklists.getChecklist(id)

	fun createChecklist(user: LoginUser, request: SaveQcChecklistRequest): Long = checklists.createChecklist(user, request)

	fun updateChecklist(user: LoginUser, id: Long, request: SaveQcChecklistRequest) = checklists.updateChecklist(user, id, request)

	fun deleteChecklist(user: LoginUser, id: Long) = checklists.deleteChecklist(user, id)

	fun listPlans(user: LoginUser, status: String?): List<QcCheckPlanVo> = plans.listPlans(user, status)

	fun getPlan(user: LoginUser, id: Long): QcCheckPlanVo = plans.getPlan(user, id)

	fun createPlan(user: LoginUser, request: CreateQcCheckPlanRequest): CreateQcCheckPlanResult = plans.createPlan(user, request)

	fun updatePlan(user: LoginUser, id: Long, request: SaveQcCheckPlanRequest) = plans.updatePlan(user, id, request)

	fun startPlan(user: LoginUser, id: Long, notifyAssignee: Boolean = false): StartQcCheckResult = plans.startPlan(user, id, notifyAssignee)

	fun startBatch(user: LoginUser, batchNo: String, notifyAssignee: Boolean = false): StartQcCheckResult = plans.startBatch(user, batchNo, notifyAssignee)

	fun cancelPlan(user: LoginUser, id: Long) = plans.cancelPlan(user, id)

	fun saveRecord(user: LoginUser, planId: Long, request: SaveQcCheckRecordRequest) = records.saveRecord(user, planId, request)

	fun submitRecord(user: LoginUser, planId: Long, request: SaveQcCheckRecordRequest) = records.submitRecord(user, planId, request)

	fun createIssue(user: LoginUser, planId: Long, request: SaveQcCheckIssueRequest): Long = issues.createIssue(user, planId, request)

	fun deleteIssue(user: LoginUser, planId: Long, issueId: Long) = issues.deleteIssue(user, planId, issueId)

	fun closePlan(user: LoginUser, planId: Long) = plans.closePlan(user, planId)

	fun assignIssue(user: LoginUser, planId: Long, issueId: Long, request: AssignQcCheckIssueRequest) = issues.assignIssue(user, planId, issueId, request)

	fun listMyOpenIssues(user: LoginUser): List<QcCheckIssueTodoVo> = issues.listMyOpenIssues(user)

	fun listMyIssues(user: LoginUser, status: String?): List<QcCheckIssueTodoVo> = issues.listMyIssues(user, status)

	fun listMySelfItems(user: LoginUser): List<QcCheckItemTodoVo> = issues.listMySelfItems(user)

	fun getMyIssue(user: LoginUser, issueId: Long): QcCheckIssueDetailVo = issues.getMyIssue(user, issueId)

	fun listPendingOpenIssues(user: LoginUser): List<QcCheckIssueTodoVo> = issues.listPendingOpenIssues(user)

	fun completeMyIssue(user: LoginUser, issueId: Long, request: CompleteQcCheckIssueRequest) = issues.completeMyIssue(user, issueId, request)

	fun completeMyItem(user: LoginUser, scoreId: Long, request: CompleteQcCheckItemRequest) = issues.completeMyItem(user, scoreId, request)

	fun saveScoreEvidence(user: LoginUser, planId: Long, scoreId: Long, request: CompleteQcCheckItemRequest) = issues.saveScoreEvidence(user, planId, scoreId, request)

	fun completeIssue(user: LoginUser, planId: Long, issueId: Long, request: CompleteQcCheckIssueRequest) = issues.completeIssue(user, planId, issueId, request)

	fun followupIssue(user: LoginUser, planId: Long, issueId: Long, request: FollowupQcCheckIssueRequest) = issues.followupIssue(user, planId, issueId, request)
}