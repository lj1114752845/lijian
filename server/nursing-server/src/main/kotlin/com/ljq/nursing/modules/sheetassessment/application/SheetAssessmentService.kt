package com.ljq.nursing.modules.sheetassessment.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.sheetassessment.api.dto.SaveSheetAssessmentDraftRequest
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentIdVo
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentSummaryVo
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentVo
import com.ljq.nursing.modules.sheetassessment.api.dto.SubmitSheetAssessmentRequest
import com.ljq.nursing.modules.sheetassessment.application.access.SheetAssessmentAccess
import com.ljq.nursing.modules.sheetassessment.application.persist.PersistCommand
import com.ljq.nursing.modules.sheetassessment.application.persist.PersistMode
import com.ljq.nursing.modules.sheetassessment.application.persist.SheetAssessmentPersist
import com.ljq.nursing.modules.sheetassessment.application.query.SheetAssessmentQuery
import com.ljq.nursing.modules.sheetassessment.infra.SheetAssessmentJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant

@Service
class SheetAssessmentService(
	private val query: SheetAssessmentQuery,
	private val persistWriter: SheetAssessmentPersist,
	private val access: SheetAssessmentAccess,
	private val draftSupport: SheetAssessmentDraftSupport,
	private val realtime: RealtimePublisher,
	private val records: SheetAssessmentJdbcRepository,
	transactionManager: PlatformTransactionManager,
) {
	private val tx = TransactionTemplate(transactionManager)

	fun list(
		user: LoginUser,
		cureNo: String,
		sheetCode: String? = null,
		status: Int? = null,
		from: Instant? = null,
		to: Instant? = null,
		includeDetails: Boolean = false,
		scope: String? = null,
	): List<SheetAssessmentSummaryVo> =
		query.list(user, cureNo, sheetCode, status, from, to, includeDetails, scope)

	fun open(user: LoginUser, id: String): SheetAssessmentVo = query.open(user, id)

	fun deleteDraft(user: LoginUser, id: String) {
		val row = records.findById(id.trim()) ?: throw BizException.badRequest("评估单不存在")
		access.assertCureInScope(user, row.cureNo)
		access.assertCanAccessSheet(user, row.sheetCode)
		tx.executeWithoutResult { draftSupport.deleteDraftCascade(row) }
		realtime.assessChanged(row.cureNo, op = "DELETE")
	}

	fun saveDraft(request: SaveSheetAssessmentDraftRequest, operator: LoginUser): SheetAssessmentIdVo =
		persistWriter.persist(
			PersistCommand(
				id = request.id,
				mode = PersistMode.DRAFT,
				sheetCode = request.sheetCode,
				patientId = request.patientId,
				cureNo = request.cureNo,
				visitId = request.visitId,
				score = request.score,
				recordTime = request.recordTime,
				details = request.details,
				detailsProvided = true,
				detailsMerge = request.detailsMerge,
				signerId = null,
				signerName = null,
				subSheets = request.subSheets,
			),
			operator,
		)

	fun submit(request: SubmitSheetAssessmentRequest, operator: LoginUser): SheetAssessmentIdVo =
		persistWriter.persist(
			PersistCommand(
				id = request.id,
				mode = PersistMode.ARCHIVE,
				sheetCode = request.sheetCode,
				patientId = request.patientId,
				cureNo = request.cureNo,
				visitId = request.visitId,
				score = request.score,
				recordTime = request.recordTime,
				details = request.details.orEmpty(),
				detailsProvided = request.details != null,
				detailsMerge = request.detailsMerge,
				signerId = request.signerId,
				signerName = request.signerName,
				nurseTaskId = request.nurseTaskId,
				bloodBagId = request.bloodBagId,
				bloodAction = request.bloodAction,
				bloodProofs = request.bloodProofs,
				bloodRemark = request.bloodRemark,
				subSheets = request.subSheets,
			),
			operator,
		)
}
