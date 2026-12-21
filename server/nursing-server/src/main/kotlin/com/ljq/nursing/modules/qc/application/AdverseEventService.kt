package com.ljq.nursing.modules.qc.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.qc.api.dto.AdverseActionTodoVo
import com.ljq.nursing.modules.qc.api.dto.AdverseEventReviewRequest
import com.ljq.nursing.modules.qc.api.dto.AdverseEventVo
import com.ljq.nursing.modules.qc.api.dto.AdverseSourceSheetPreviewVo
import com.ljq.nursing.modules.qc.api.dto.AdverseSourceSheetVo
import com.ljq.nursing.modules.qc.api.dto.CompleteAdverseActionRequest
import com.ljq.nursing.modules.qc.api.dto.CreateAdverseEventRequest
import com.ljq.nursing.modules.qc.api.dto.FollowupAdverseActionRequest
import com.ljq.nursing.modules.qc.api.dto.SaveAdverseActionRequest
import com.ljq.nursing.modules.qc.api.dto.SaveAdverseRcaRequest
import com.ljq.nursing.modules.qc.api.dto.UpdateAdverseEventRequest
import com.ljq.nursing.modules.qc.application.adverse.AdverseActionService
import com.ljq.nursing.modules.qc.application.adverse.AdverseQueryService
import com.ljq.nursing.modules.qc.application.adverse.AdverseReportService
import com.ljq.nursing.modules.qc.application.adverse.AdverseReviewService
import com.ljq.nursing.security.web.LoginUser
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

/**
 * 不良事件门面：业务已按职责拆分至 application/adverse 子服务（事务随子服务 bean 生效），
 * 本类仅保留原公开签名做委托，Controller 与跨模块（CareRuleEngine 文书归档）调用零改动。
 */
@Service
class AdverseEventService @Autowired constructor(
	private val reports: AdverseReportService,
	private val reviews: AdverseReviewService,
	private val actions: AdverseActionService,
	private val queries: AdverseQueryService,
) {
	fun list(
		user: LoginUser,
		status: String?,
		eventType: String?,
		occurrenceKind: String?,
		wardCode: String? = null,
		deptCode: String? = null,
	): List<AdverseEventVo> = queries.list(user, status, eventType, occurrenceKind, wardCode, deptCode)

	fun get(user: LoginUser, id: Long): AdverseEventVo = queries.get(user, id)

	fun getSourceSheet(user: LoginUser, id: Long): AdverseSourceSheetVo = queries.getSourceSheet(user, id)

	fun getSourceSheetPreview(user: LoginUser, id: Long): AdverseSourceSheetPreviewVo = queries.getSourceSheetPreview(user, id)

	fun create(user: LoginUser, request: CreateAdverseEventRequest): Long = reports.create(user, request)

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
	): Long = reports.createOrUpdateFromSheetSource(
		eventType, severity, occurredAtRaw, title, description, immediateAction,
		wardCode, cureNo, patientName, bedNo, sourceSheetCode, sourceRecordId,
		reporterEmpNo, reporterName, submit, actor,
	)

	fun listMine(user: LoginUser, status: String?): List<AdverseEventVo> = queries.listMine(user, status)

	fun getMine(user: LoginUser, id: Long): AdverseEventVo = queries.getMine(user, id)

	fun updateMine(user: LoginUser, id: Long, request: UpdateAdverseEventRequest) = reports.updateMine(user, id, request)

	fun submitMine(user: LoginUser, id: Long) = reports.submitMine(user, id)

	fun update(user: LoginUser, id: Long, request: UpdateAdverseEventRequest) = reports.update(user, id, request)

	fun submit(user: LoginUser, id: Long) = reports.submit(user, id)

	fun startAnalysis(user: LoginUser, id: Long, request: AdverseEventReviewRequest) = reviews.startAnalysis(user, id, request)

	fun returnBack(user: LoginUser, id: Long, request: AdverseEventReviewRequest) = reviews.returnBack(user, id, request)

	fun saveRca(user: LoginUser, id: Long, request: SaveAdverseRcaRequest) = reviews.saveRca(user, id, request)

	fun listMyOpenActions(user: LoginUser): List<AdverseActionTodoVo> = actions.listMyOpenActions(user)

	fun listPendingOpenActions(user: LoginUser): List<AdverseActionTodoVo> = actions.listPendingOpenActions(user)

	fun completeMyAction(user: LoginUser, actionId: Long, request: CompleteAdverseActionRequest) = actions.completeMyAction(user, actionId, request)

	fun addAction(user: LoginUser, id: Long, request: SaveAdverseActionRequest): Long = actions.addAction(user, id, request)

	fun updateAction(user: LoginUser, eventId: Long, actionId: Long, request: SaveAdverseActionRequest) = actions.updateAction(user, eventId, actionId, request)

	fun deleteAction(user: LoginUser, eventId: Long, actionId: Long) = actions.deleteAction(user, eventId, actionId)

	fun followupAction(user: LoginUser, eventId: Long, actionId: Long, request: FollowupAdverseActionRequest) = actions.followupAction(user, eventId, actionId, request)

	fun close(user: LoginUser, id: Long, request: AdverseEventReviewRequest) = reviews.close(user, id, request)
}