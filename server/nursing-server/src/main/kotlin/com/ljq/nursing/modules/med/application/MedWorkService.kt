package com.ljq.nursing.modules.med.application

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.application.BedsideFlowConfigService
import com.ljq.nursing.modules.bedside.application.BedsideStepUi
import com.ljq.nursing.modules.bedside.application.BedsideWorkKinds
import com.ljq.nursing.modules.bedside.application.BedsideWorkScope
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.med.api.dto.MedWorkVo
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service

/**
 * 用药作业列表（只读）。
 * 执行统一走 [com.ljq.nursing.modules.bedside.application.BedsideStepService]，
 * 业务差异由 [MedStepHandler] 承担，本服务不再持有执行端点。
 */
@Service
class MedWorkService(
	private val works: BedsideWorkJdbcRepository,
	private val scope: BedsideWorkScope,
	private val stepUi: BedsideStepUi,
	private val flow: BedsideFlowConfigService,
	private val mapper: ObjectMapper,
) {
	fun listByWard(user: LoginUser, wardCode: String, status: String?, myPatients: Boolean = false): List<MedWorkVo> {
		val ward = wardCode.trim()
		if (ward.isEmpty()) throw BizException.badRequest("病区不能为空")
		scope.assertWardInScope(user, ward)
		return works.listByWard(
			scope.wardKeys(ward),
			status,
			BedsideWorkKinds.MED,
			viewerEmpNo = user.empNo,
			myPatients = myPatients,
		).map { toVo(it) }
	}

	fun listByCure(user: LoginUser, cureNo: String, status: String?): List<MedWorkVo> {
		val cure = cureNo.trim()
		if (cure.isEmpty()) throw BizException.badRequest("诊疗号不能为空")
		scope.assertCureInScope(user, cure)
		return works.listByCureNo(cure, status, BedsideWorkKinds.MED).map { toVo(it) }
	}

	private fun toVo(row: BedsideWorkRow): MedWorkVo {
		// 每行只解析一次当前动作；其余 UI 字段走纯解析，避免重复查询当前流程动作。
		val step = stepUi.currentActionRow(row)
		return MedWorkVo(
			id = row.id,
			category = row.category,
			flowVersion = row.flowVersion,
			status = row.status,
			currentAction = row.currentAction?.trim()?.takeIf { it.isNotEmpty() } ?: step?.action,
			cureNo = row.cureNo,
			patientId = row.patientId,
			visitId = row.visitId,
			wardCode = row.wardCode,
			title = row.title,
			barcode = row.barcode,
			sourceType = row.sourceType,
			sourceRefId = row.sourceRefId,
			payload = parsePayload(row.payload),
			beforeComplete = flow.scanSteps(step),
			nextActionName = step?.actionName,
			nextSheetCode = flow.sheetCode(step),
			requireSecondCheck = flow.secondCheck(step),
			planTime = row.planTime,
			dueTime = row.dueTime,
			startedAt = row.startedAt,
			endedAt = row.endedAt,
		)
	}

	private fun parsePayload(raw: String?): Map<String, Any?>? {
		if (raw.isNullOrBlank()) return null
		return try {
			mapper.readValue(raw, object : TypeReference<Map<String, Any?>>() {})
		} catch (_: Exception) {
			null
		}
	}
}
