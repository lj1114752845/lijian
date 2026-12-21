package com.ljq.nursing.modules.care.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.care.api.dto.ApplyCareMeasuresRequest
import com.ljq.nursing.modules.care.api.dto.ApplyCareMeasuresVo
import com.ljq.nursing.modules.care.api.dto.CareMeasureItemVo
import com.ljq.nursing.modules.care.api.dto.CareMeasurePromptVo
import com.ljq.nursing.modules.care.application.measure.CareMeasureSelectionService
import com.ljq.nursing.modules.patient.infra.PatVisitRiskJdbcRepository
import com.ljq.nursing.modules.sheetassessment.infra.SheetAssessmentJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional

@Service
class CareMeasureService(
	private val measures: CareMeasureSelectionService,
	private val records: SheetAssessmentJdbcRepository,
	private val visits: PatVisitRiskJdbcRepository,
) {
	@Transactional(isolation = Isolation.READ_COMMITTED)
	fun applySelected(req: ApplyCareMeasuresRequest, operator: LoginUser): ApplyCareMeasuresVo {
		val patientId = req.patientId.trim()
		val cureNo = req.cureNo.trim()
		val tpl = req.tplCode.trim()
		val visitId = req.visitId?.trim()?.ifBlank { null }
		val sourceRecordId = req.sourceRecordId?.trim()?.ifBlank { null }
		val sourceSheetCode = req.sourceSheetCode?.trim()?.ifBlank { null }
		if (patientId.isEmpty()) throw BizException.badRequest("patientId 不能为空")
		if (cureNo.isEmpty()) throw BizException.badRequest("cureNo 不能为空")
		if (tpl.isEmpty()) throw BizException.badRequest("tplCode 不能为空")

		assertPatientMatchesCure(patientId, cureNo, visitId)
		if (sourceRecordId != null) {
			assertRecordBelongsToPatient(sourceRecordId, patientId, cureNo, visitId, sourceSheetCode)
		}

		val selections = LinkedHashMap<String, CareMeasureSelection>()
		for (row in req.items) {
			val code = row.itemCode.trim().uppercase()
			if (code.isEmpty() || selections.containsKey(code)) continue
			selections[code] = CareMeasureSelection(
                freq = row.freq?.trim()?.ifBlank { null },
                generateCount = row.generateCount,
            )
		}
		val planId = measures.applySelectedMeasures(
			tplCode = tpl,
			selections = selections,
			patientId = patientId,
			visitId = visitId,
			cureNo = cureNo,
			ruleCode = req.sourceRuleCode?.trim()?.ifBlank { null },
			reason = req.reason?.trim()?.ifBlank { null },
			recordId = sourceRecordId,
			sheetCode = sourceSheetCode,
			operator = operator,
		)
		return ApplyCareMeasuresVo(planId = planId, appliedItemCodes = selections.keys.toList())
	}

	/** 请求中的 patientId/visitId 必须与 cureNo 对应就诊一致，防止跨患者开计划。 */
	private fun assertPatientMatchesCure(patientId: String, cureNo: String, visitId: String?) {
		val visitPatientId = visits.findPatientIdByCureNo(cureNo)
			?: throw BizException.badRequest("未找到诊疗号对应就诊：$cureNo")
		if (!visitPatientId.equals(patientId, ignoreCase = true)) {
			throw BizException.badRequest("患者与诊疗号不一致，已拒绝开护理措施")
		}
		if (visitId != null) {
			val resolvedVisitId = visits.findVisitIdByCureNo(cureNo)?.toString()
			if (resolvedVisitId == null || resolvedVisitId != visitId) {
				throw BizException.badRequest("就诊与诊疗号不一致，已拒绝开护理措施")
			}
		}
	}

	/** 来源文书必须属于同一患者、就诊与文书类型。 */
	private fun assertRecordBelongsToPatient(
		recordId: String,
		patientId: String,
		cureNo: String,
		visitId: String?,
		sheetCode: String?,
	) {
		val row = records.findById(recordId)
			?: throw BizException.badRequest("来源文书不存在：$recordId")
		if (!row.patientId.trim().equals(patientId, ignoreCase = true) ||
			!row.cureNo.trim().equals(cureNo, ignoreCase = true)
		) {
			throw BizException.badRequest("来源文书与所选病人不一致，已拒绝开护理措施")
		}
		if (sheetCode != null && !sheetCode.equals(row.sheetCode, ignoreCase = true)) {
			throw BizException.badRequest("来源文书类型不一致，已拒绝开护理措施")
		}
		val recordVisit = row.visitId?.trim()?.ifBlank { null }
		if (visitId != null && (recordVisit == null || visitId != recordVisit)) {
			throw BizException.badRequest("来源文书就诊与所选病人不一致，已拒绝开护理措施")
		}
	}
}

fun CareMeasurePrompt.toVo() = CareMeasurePromptVo(
	ruleCode = ruleCode,
	tplCode = tplCode,
	tplName = tplName,
	reason = reason,
	items = items.map { item ->
		val execution = executions[item.itemCode.trim().uppercase()]
		CareMeasureItemVo(
			itemCode = item.itemCode,
			itemName = item.itemName,
			freq = item.freq,
			execType = item.execType,
			execLimit = if (item.execType == CareMeasureExecTypes.PATROL) CareExecLimit.effective(item) else null,
			exists = execution?.exists == true,
			executed = execution?.executed == true,
			active = execution?.active == true,
			activeFreq = execution?.activeFreq,
			activeExecLimit = execution?.activeExecLimit,
		)
	},
)
