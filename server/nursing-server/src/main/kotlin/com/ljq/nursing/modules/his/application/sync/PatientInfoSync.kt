package com.ljq.nursing.modules.his.application.sync

import com.fasterxml.jackson.databind.JsonNode
import com.ljq.his.api.integration.AllergyActions
import com.ljq.his.api.integration.DiagnosisActions
import com.ljq.his.api.integration.IsolationActions
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.allergy.infra.AllergyJdbcRepository
import com.ljq.nursing.modules.his.application.HisApplySummary
import com.ljq.nursing.modules.his.application.HisRuleTrigger
import com.ljq.nursing.modules.patient.infra.core.CoreVisitJdbcRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * 患者信息入站：过敏 / 隔离 / 诊断。
 * 原 HisClinicalSyncService.applyAllergy/applyIsolation/applyDiagnosis，行为不变。
 */
@Service
class PatientInfoSync(
	private val allergies: AllergyJdbcRepository,
	private val visits: CoreVisitJdbcRepository,
	private val support: HisSyncSupport,
) {
	/** 每次访问取当前时间：单例服务不得把审计时间冻结在启动时刻。 */
	private val actor: AuditActor
		get() = AuditActor(empNo = "HIS", name = "HIS同步")

	@Transactional
	fun applyAllergy(body: JsonNode, action: String = AllergyActions.RECORDED): HisApplySummary {
		val mrn = HisJson.text(body, "medicalRecordNo")
			?: throw BizException.badRequest("medicalRecordNo 不能为空")
		val patientId = HisJson.text(body, "patientId")
		val replaceAll = body.path("replaceAll").asBoolean(false)
		val bodyCancel = HisJson.text(body, "op")?.equals("CANCEL", ignoreCase = true) == true
		val cureNo = HisJson.text(body, "visitNo")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw BizException.badRequest("cureNo 不能为空")
		var disabled = 0
		if (replaceAll) {
			disabled = allergies.deactivateAllByMrn(mrn, actor)
		}
		val list = body.path("allergies")
		if (!list.isArray) {
			val cn = cureNo
			support.notifyPatient(cn, "ALLERGY")
			return HisApplySummary(
				disabled = disabled,
				skipped = 1,
				ruleTrigger = if (replaceAll) support.allergyRuleTrigger(cn, mrn, patientId, action) else null,
			)
		}
		var created = 0
		var updated = 0
		for (item in list) {
			val code = HisJson.text(item, "allergenCode")?.trim().orEmpty()
			if (code.isEmpty()) {
				throw BizException.badRequest("allergenCode 不能为空")
			}
			val itemCancel = bodyCancel
				|| HisJson.text(item, "op")?.equals("CANCEL", ignoreCase = true) == true
				|| item.path("active").takeIf { !it.isMissingNode && !it.isNull }?.asBoolean(true) == false
			if (itemCancel) {
				disabled += allergies.deactivateByMrnAndCode(mrn, code, actor)
				continue
			}
			val name = HisJson.text(item, "allergenName") ?: code
			val isNew = allergies.upsertHis(
				patientId = patientId,
				mrn = mrn,
				cureNo = cureNo,
				allergenCode = code,
				allergenName = name,
				allergyType = HisJson.text(item, "allergyType"),
				reaction = HisJson.text(item, "reaction"),
				severityCode = HisJson.text(item, "severityCode"),
				severityName = HisJson.text(item, "severityName"),
				recordedTime = HisJson.parseInstant(HisJson.text(item, "recordedTime")),
				actor = actor,
			)
			if (isNew) created++ else updated++
		}
		support.notifyPatient(cureNo, "ALLERGY")
		return HisApplySummary(
			created = created,
			updated = updated,
			disabled = disabled,
			ruleTrigger = support.allergyRuleTrigger(cureNo, mrn, patientId, action),
		)
	}

	@Transactional
	fun applyIsolation(body: JsonNode, action: String = IsolationActions.UPDATED): HisApplySummary {
		val cureNo = HisJson.text(body, "visitNo")
			?: throw BizException.badRequest("cureNo 不能为空")
		val visitId = visits.findVisitIdByCureNo(cureNo)
			?: throw BizException.badRequest("就诊不存在: $cureNo")
		val flag = HisJson.bool(body, "isolationFlag")
		val patientId = visits.findPatientIdByVisitId(visitId).orEmpty()
		support.notifyPatient(cureNo, "ISOLATION")
		return HisApplySummary(
			updated = 1,
			ruleTrigger = if (patientId.isNotEmpty()) {
				HisRuleTrigger(
					eventCode = action,
					patientId = patientId,
					visitId = visitId.toString(),
					cureNo = cureNo,
					payload = mapOf(
						"isolationFlag" to flag,
						"isolationName" to HisJson.text(body, "isolationName"),
						"isolationCode" to HisJson.text(body, "isolationCode"),
					),
				)
			} else {
				null
			},
		)
	}

	/** 诊断入站：更新就诊主诊断。 */
	@Transactional
	fun applyDiagnosis(body: JsonNode, action: String = DiagnosisActions.RECORDED): HisApplySummary {
		val cureNo = HisJson.text(body, "visitNo")
			?: throw BizException.badRequest("cureNo 不能为空")
		val name = HisJson.text(body, "diagnosis")
			?: throw BizException.badRequest("diagnosis 不能为空")
		val code = HisJson.text(body, "diagnosisCode")
		val visitId = visits.findVisitIdByCureNo(cureNo)
			?: throw BizException.badRequest("就诊不存在: $cureNo")
		val n = visits.updateDiagnosis(visitId, name, code, actor)
		support.notifyPatient(cureNo, "DIAGNOSIS")
		val base = if (n > 0) HisApplySummary(updated = 1) else HisApplySummary(skipped = 1)
		return support.summaryWithVisitTrigger(
			base,
			action,
			cureNo,
			mapOf("diagnosis" to name, "diagnosisCode" to code),
		)
	}
}