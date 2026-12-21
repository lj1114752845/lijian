package com.ljq.nursing.modules.infusion.application

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.application.BedsideStepUi
import com.ljq.nursing.modules.bedside.application.BedsideWorkKinds
import com.ljq.nursing.modules.bedside.application.BedsideWorkScope
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.infusion.api.dto.InfusionWorkVo
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service

/**
 * 输液作业列表（只读）。
 * 开始/结束统一走 [com.ljq.nursing.modules.bedside.application.BedsideStepService]，
 * 成组联动由 [InfusionStepHandler] 承担。
 */
@Service
class InfusionWorkService(
	private val works: BedsideWorkJdbcRepository,
	private val scope: BedsideWorkScope,
	private val stepUi: BedsideStepUi,
	private val mapper: ObjectMapper,
) {
	fun listByWard(user: LoginUser, wardCode: String, status: String?, myPatients: Boolean = false): List<InfusionWorkVo> {
		val ward = wardCode.trim()
		if (ward.isEmpty()) throw BizException.badRequest("病区不能为空")
		scope.assertWardInScope(user, ward)
		return works.listByWard(
			scope.wardKeys(ward),
			status,
			setOf(BedsideWorkKinds.INFUSION),
			viewerEmpNo = user.empNo,
			myPatients = myPatients,
		).map { toVo(it) }
	}

	fun listByCure(user: LoginUser, cureNo: String, status: String?): List<InfusionWorkVo> {
		val cure = cureNo.trim()
		if (cure.isEmpty()) throw BizException.badRequest("诊疗号不能为空")
		scope.assertCureInScope(user, cure)
		return works.listByCureNo(cure, status, setOf(BedsideWorkKinds.INFUSION)).map { toVo(it) }
	}

	private fun toVo(row: BedsideWorkRow): InfusionWorkVo =
		InfusionWorkVo(
			id = row.id,
			category = row.category,
			flowVersion = row.flowVersion,
			status = row.status,
			currentAction = stepUi.currentAction(row),
			cureNo = row.cureNo,
			patientId = row.patientId,
			visitId = row.visitId,
			wardCode = row.wardCode,
			title = row.title,
			barcode = row.barcode,
			sourceType = row.sourceType,
			sourceRefId = row.sourceRefId,
			payload = parsePayload(row.payload),
			beforeComplete = stepUi.beforeCompleteSteps(row),
			nextActionName = stepUi.currentActionName(row),
			nextSheetCode = stepUi.currentSheetCode(row),
			requireSecondCheck = stepUi.requireSecondCheck(row),
			promptRates = stepUi.promptRates(row),
			planTime = row.planTime,
			dueTime = row.dueTime,
			startedAt = row.startedAt,
			endedAt = row.endedAt,
		)

	private fun parsePayload(raw: String?): Map<String, Any?>? {
		if (raw.isNullOrBlank()) return null
		return try {
			mapper.readValue(raw, object : TypeReference<Map<String, Any?>>() {})
		} catch (_: Exception) {
			null
		}
	}
}
