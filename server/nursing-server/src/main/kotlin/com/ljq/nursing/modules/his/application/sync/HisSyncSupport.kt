package com.ljq.nursing.modules.his.application.sync

import com.ljq.his.api.integration.AllergyActions
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.allergy.infra.AllergyJdbcRepository
import com.ljq.nursing.modules.bedside.application.BedsideFlowConfigService
import com.ljq.nursing.modules.his.application.HisApplySummary
import com.ljq.nursing.modules.his.application.HisRuleTrigger
import com.ljq.nursing.modules.his.application.LabExamRequestFields
import com.ljq.nursing.modules.his.infra.HisClinicalInboundJdbcRepository
import com.ljq.nursing.modules.patient.infra.core.CoreVisitJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.transfusion.application.TransfusionInboundService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/** 就诊快照（原 HisClinicalSyncService.VisitSnap）。 */
data class VisitSnap(val patientId: String, val visitId: String?, val wardCode: String?)

/**
 * HIS 临床入站共享支撑：就诊快照 / 规则触发 / 实时通知 / 过敏触发 / 输血取消 / 流程首步。
 * 原 HisClinicalSyncService 多使用者共享 helper，行为不变。
 */
@Component
class HisSyncSupport(
	private val clinical: HisClinicalInboundJdbcRepository,
	private val allergies: AllergyJdbcRepository,
	private val visits: CoreVisitJdbcRepository,
	private val bedsideFlow: BedsideFlowConfigService,
	private val realtime: RealtimePublisher,
	private val bloodInbound: TransfusionInboundService,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	fun firstAction(category: String): String? =
		bedsideFlow.firstStep(category, BedsideFlowConfigService.DEFAULT_VERSION)?.action

	/** 入站落库后交给护理规则的标准触发。 */
	fun triggerOf(
		eventCode: String,
		visit: VisitSnap,
		cureNo: String,
		payload: Map<String, Any?> = emptyMap(),
	) = HisRuleTrigger(
		eventCode = eventCode,
		patientId = visit.patientId,
		visitId = visit.visitId,
		cureNo = cureNo.trim(),
		payload = payload,
	)

	fun summaryWithVisitTrigger(
		base: HisApplySummary,
		eventCode: String,
		cureNo: String?,
		payload: Map<String, Any?> = emptyMap(),
	): HisApplySummary {
		val cure = cureNo?.trim()?.takeIf { it.isNotEmpty() } ?: return base
		val visit = visitSnapshot(cure)
			?: throw BizException.badRequest("就诊不存在（cureNo=$cure），无法触发护理规则")
		return base.withTrigger(triggerOf(eventCode, visit, cure, payload))
	}

	/** 单次入站请求内按 cureNo 缓存，避免循环内重复查就诊。 */
	fun visitSnapshot(
		cureNo: String,
		cache: MutableMap<String, VisitSnap?>? = null,
	): VisitSnap? {
		val key = cureNo.trim()
		if (key.isEmpty()) return null
		if (cache != null && cache.containsKey(key)) {
			return cache[key]
		}
		val snap = visits.findSnapshotByCureNo(key)?.let {
			VisitSnap(
				patientId = it.patientId,
				visitId = it.visitId.toString(),
				wardCode = it.wardCode,
			)
		}
		cache?.put(key, snap)
		return snap
	}

	/**
	 * HIS 停止/作废输血医嘱或执行单：按医嘱关联的用血申请单/诊疗号取消未开始的血袋。
	 * 已开始输注的血袋不自动中止，由护士按临床情况处理。
	 */
	fun cancelBloodByOrder(hisOrderId: String?, fallbackCureNo: String?): Int {
		val id = hisOrderId?.trim().orEmpty()
		if (id.isEmpty()) return 0
		val info = clinical.findOrderCancelInfo(id) ?: return 0
		val cure = info.cureNo.ifEmpty { fallbackCureNo?.trim().orEmpty() }
		if (cure.isEmpty()) return 0
		val isBlood = info.orderClass?.equals("BLOOD", ignoreCase = true) == true ||
			!info.applyNo.isNullOrEmpty()
		if (!isBlood) return 0
		return bloodInbound.cancelByHisOrder(cure, info.applyNo, "HIS停止/作废输血医嘱")
	}

	/**
	 * 检查/检验申请状态展示态共用更新（按 apply_no 定位 his_order）。
	 * 纯展示层——不建任务/作业、零出站；无匹配医嘱 skipped。标准5态由 adapter 归一，护理不猜码。
	 */
	fun applyRequestStatus(
		body: com.fasterxml.jackson.databind.JsonNode,
		eventCode: String,
		notifyOp: String,
		actor: AuditActor,
	): HisApplySummary {
		val requestId = HisJson.text(body, LabExamRequestFields.REQUEST_ID)
			?: throw BizException.badRequest("requestId 不能为空")
		val applyStatus = HisJson.text(body, "applyStatus")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw BizException.badRequest("applyStatus 不能为空")
		val raw = HisJson.text(body, "applyStatusRaw")
		val n = clinical.updateApplyStatusByApplyNo(requestId, applyStatus, raw, actor)
		val cureNo = HisJson.text(body, "visitNo")
		if (n > 0 && !cureNo.isNullOrBlank()) notifyPatient(cureNo, notifyOp)
		val base = if (n > 0) HisApplySummary(updated = n) else HisApplySummary(skipped = 1)
		return summaryWithVisitTrigger(
			base,
			eventCode,
			cureNo,
			mapOf("requestId" to requestId, "applyStatus" to applyStatus, "applyStatusRaw" to raw),
		)
	}

	fun notifyTasks(cureNo: String?, op: String) {
		val cure = cureNo?.trim()?.takeIf { it.isNotEmpty() } ?: return
		try {
			realtime.taskChanged(cureNo = cure, op = op)
		} catch (ex: Exception) {
			log.warn("HIS realtime TASK_CHANGED failed cureNo={} op={}: {}", cure, op, ex.message)
		}
	}

	fun notifyPatient(cureNo: String, op: String) {
		try {
			realtime.patientChanged(cureNo = cureNo, op = op)
		} catch (ex: Exception) {
			log.warn("HIS realtime PATIENT_CHANGED failed cureNo={} op={}: {}", cureNo, op, ex.message)
		}
	}

	/** 过敏入站 → 规则触发上下文（打/清「敏」由 HIS/PATIENT_ALLERGY_UPDATE 规则完成）。 */
	fun allergyRuleTrigger(
		cureNo: String,
		mrn: String,
		patientId: String?,
		action: String = AllergyActions.RECORDED,
	): HisRuleTrigger? {
		val visitId = visits.findVisitIdByCureNo(cureNo) ?: return null
		val pid = patientId?.trim()?.ifBlank { null }
			?: visits.findPatientIdByVisitId(visitId)
			?: return null
		val hasActive = allergies.listByMedicalRecordNo(mrn).isNotEmpty()
		return HisRuleTrigger(
			eventCode = action,
			patientId = pid,
			visitId = visitId.toString(),
			cureNo = cureNo,
			payload = mapOf(
				"medicalRecordNo" to mrn,
				"hasActiveAllergy" to hasActive,
			),
		)
	}
}