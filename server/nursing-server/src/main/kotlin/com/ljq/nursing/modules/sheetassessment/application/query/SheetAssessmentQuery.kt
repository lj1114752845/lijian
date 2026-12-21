package com.ljq.nursing.modules.sheetassessment.application.query

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.sheet.application.SheetKinds
import com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentDetailCellVo
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentSummaryVo
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentVo
import com.ljq.nursing.modules.sheetassessment.application.FlowSheetReference
import com.ljq.nursing.modules.sheetassessment.application.access.SheetAssessmentAccess
import com.ljq.nursing.modules.sheetassessment.application.details.SheetAssessmentDetails
import com.ljq.nursing.modules.sheetassessment.infra.SheetAssessmentJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import java.time.Instant

@Service
class SheetAssessmentQuery(
	private val records: SheetAssessmentJdbcRepository,
	private val sheets: SheetJdbcRepository,
	private val details: SheetAssessmentDetails,
	private val access: SheetAssessmentAccess,
	private val flowSheets: FlowSheetReference,
) {
	fun list(
		user: LoginUser,
		cureNo: String,
		sheetCode: String? = null,
		status: Int? = null,
		from: Instant? = null,
		to: Instant? = null,
		includeDetails: Boolean = false,
		scope: String? = null,
	): List<SheetAssessmentSummaryVo> {
		val key = cureNo.trim()
		if (key.isEmpty()) throw BizException.badRequest("诊疗号不能为空")
		val want = SheetKinds.normalizeScope(scope)
		if (want == SheetKinds.RECORD) access.assertCanUseRecordsScope(user)
		access.assertCureInScope(user, key)
		val codeFilter = sheetCode?.trim()?.ifBlank { null }
		if (codeFilter != null) access.assertCanAccessSheet(user, codeFilter)
		if (from != null && to != null && from.isAfter(to)) {
			throw BizException.badRequest("开始时间不能晚于结束时间")
		}
		val rows = records.findByCureNo(key, codeFilter, status, from, to, includeDetails)
		if (rows.isEmpty()) return emptyList()
		val sheetByCode = sheets.findSheetsByCodes(rows.map { it.sheetCode }.distinct())
			.associateBy { it.code.uppercase() }
		val enabledByCode = sheets.findLookupEnabled().associateBy { it.code.uppercase() }
		val visibilityOf: (String) -> SheetAssessmentAccess.SheetVisibility? = { code ->
			val normalized = code.trim().uppercase()
			val row = enabledByCode[normalized] ?: sheetByCode[normalized]
			row?.let {
				SheetAssessmentAccess.SheetVisibility(
					recordVisible = it.recordVisible == 1,
					assessHidden = it.assessHidden == 1,
				)
			}
		}
		val flowReferenced = flowSheets.referencedCodes()
		val isFlowSheet: (String) -> Boolean = { code -> code.trim().uppercase() in flowReferenced }
		return rows.mapNotNull { row ->
			if (!access.canAccessSheet(user, row.sheetCode, visibilityOf, isFlowSheet)) return@mapNotNull null
			val visibility = visibilityOf(row.sheetCode)
			if (want == SheetKinds.RECORD && visibility?.recordVisible != true) return@mapNotNull null
			if (want == SheetKinds.ASSESS && visibility?.assessHidden != false) return@mapNotNull null
			val sheet = sheetByCode[row.sheetCode.uppercase()]
			toSummary(row, sheet?.name, includeDetails)
		}
	}

	fun open(user: LoginUser, id: String): SheetAssessmentVo {
		val row = records.findById(id.trim()) ?: throw BizException.badRequest("评估单不存在")
		access.assertCureInScope(user, row.cureNo)
		access.assertCanAccessSheet(user, row.sheetCode)
		val cells = details.forOpen(row)
		val sheetName = sheets.findSheet(row.sheetCode)?.name
		return toVo(row, sheetName, cells)
	}

	private fun toSummary(
		row: SheetAssessmentJdbcRepository.RecordRow,
		sheetName: String?,
		includeDetails: Boolean,
	) = SheetAssessmentSummaryVo(
		id = row.id,
		sheetCode = row.sheetCode,
		sheetName = sheetName,
		patientId = row.patientId,
		visitId = row.visitId,
		cureNo = row.cureNo,
		recordTime = row.recordTime,
		submitTime = row.submitTime,
		score = row.score,
		status = row.status,
		signerId = if (includeDetails) row.signerId else null,
		signerName = if (includeDetails) row.signerName else null,
		signTime = if (includeDetails) row.signTime else null,
		details = if (includeDetails) details.forOpen(row) else null,
		createTime = row.createTime,
		createName = row.createName,
		updateTime = row.updateTime,
		updateName = row.updateName,
	)

	private fun toVo(
		row: SheetAssessmentJdbcRepository.RecordRow,
		sheetName: String?,
		details: Map<String, SheetAssessmentDetailCellVo>,
	) = SheetAssessmentVo(
		id = row.id,
		sheetCode = row.sheetCode,
		sheetName = sheetName,
		patientId = row.patientId,
		visitId = row.visitId,
		cureNo = row.cureNo,
		recordTime = row.recordTime,
		submitTime = row.submitTime,
		score = row.score,
		status = row.status,
		signerId = row.signerId,
		signerName = row.signerName,
		signTime = row.signTime,
		createTime = row.createTime,
		createBy = row.createBy,
		createName = row.createName,
		updateTime = row.updateTime,
		updateBy = row.updateBy,
		updateName = row.updateName,
		details = details,
	)
}
