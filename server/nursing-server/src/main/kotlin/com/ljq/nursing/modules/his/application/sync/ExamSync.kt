package com.ljq.nursing.modules.his.application.sync

import com.fasterxml.jackson.databind.JsonNode
import com.ljq.his.api.integration.ExamActions
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.his.application.HisApplySummary
import com.ljq.nursing.modules.his.application.LabExamRequestFields
import com.ljq.nursing.modules.his.application.LabExamRequestStatuses
import com.ljq.nursing.modules.his.infra.HisClinicalInboundJdbcRepository
import com.ljq.nursing.modules.nursetask.application.NurseTaskSourceTypes
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * 检查入站：申请不建护理待办（非护理业务，保留规则触发）/ 报告落库。
 */
@Service
class ExamSync(
	private val clinical: HisClinicalInboundJdbcRepository,
	private val tasks: NurseTaskJdbcRepository,
	private val support: HisSyncSupport,
) {
	/** 每次访问取当前时间：单例服务不得把审计时间冻结在启动时刻。 */
	private val actor: AuditActor
		get() = AuditActor(empNo = "HIS", name = "HIS同步")

	/**
	 * 检查申请：不建护理待办（检查由医生开单/检查科室执行，非护理业务）；
	 * CANCELLED 仍级联取消历史待办；保留规则触发供护理计划/检查检验后续接入。
	 */
	@Transactional
	fun applyExamRequest(body: JsonNode, action: String = ExamActions.REQUESTED): HisApplySummary {
		val requestId = HisJson.text(body, LabExamRequestFields.REQUEST_ID)
			?: throw BizException.badRequest("requestId 不能为空")
		if (LabExamRequestStatuses.isCancel(HisJson.text(body, LabExamRequestFields.STATUS))) {
			val cureNo = HisJson.text(body, "visitNo")?.trim()?.takeIf { it.isNotEmpty() }
				?: throw BizException.badRequest("cureNo 不能为空")
			var n = tasks.cancelBySourceExact(NurseTaskSourceTypes.HIS_EXEC, requestId, actor)
			// 报文若带医嘱号，补一条按医嘱号的取消路径（任务 payload 已落 hisOrderId）
			HisJson.text(body, "orderId")?.trim()?.takeIf { it.isNotEmpty() }?.let {
				n += tasks.cancelOpenHisExecByHisOrderId(it, actor)
			}
			support.notifyTasks(cureNo, action)
			return support.summaryWithVisitTrigger(
				if (n > 0) HisApplySummary(updated = n) else HisApplySummary(skipped = 1),
				action,
				cureNo,
				mapOf("requestId" to requestId, "cancelled" to true, "statusOnly" to true),
			)
		}
		val cureNo = HisJson.text(body, "visitNo")
			?: throw BizException.badRequest("cureNo 不能为空")
		val visit = support.visitSnapshot(cureNo)
			?: throw BizException.badRequest("就诊不存在或未同步：$cureNo")
		val itemName = HisJson.text(body, "itemName")
			?: throw BizException.badRequest("itemName 不能为空")
		// 申请携带医嘱号 → 回写 his_order.apply_no 建立关联（状态展示按 apply_no 定位的前提）
		HisJson.text(body, "orderId")?.trim()?.takeIf { it.isNotEmpty() }?.let {
			clinical.linkApplyNoToOrder(it, requestId, actor)
		}
		// 不建待办：检查申请非护理发起/执行；报告与危急值另有通道。保留规则触发。
		return HisApplySummary(skipped = 1).withTrigger(
			support.triggerOf(
				action,
				visit,
				cureNo,
				mapOf("requestId" to requestId, "itemName" to itemName, "cancelled" to false),
			),
		)
	}

	/**
	 * 检查申请状态变更（EXAM_REQUEST_STATUS / HIRP012）：按申请单号更新 his_order.apply_status 展示态。
	 * 纯展示层——不建任务/作业、零出站；无匹配医嘱 skipped。标准态由 adapter 归一，护理不猜码。
	 */
	@Transactional
	fun applyExamRequestStatus(body: JsonNode, action: String = ExamActions.REQUEST_STATUS_CHANGED): HisApplySummary =
		support.applyRequestStatus(body, action, "EXAM", actor)

	@Transactional
	fun applyExamResult(body: JsonNode, action: String = ExamActions.RESULT): HisApplySummary {
		val reportId = HisJson.text(body, "reportId")
			?: throw BizException.badRequest("reportId 不能为空")
		val cureNo = HisJson.text(body, "visitNo")
			?: throw BizException.badRequest("cureNo 不能为空")
		val created = clinical.upsertExamReport(
			reportId = reportId,
			cureNo = cureNo,
			applyNo = HisJson.text(body, "applyNo"),
			examCode = HisJson.text(body, "examCode"),
			examName = HisJson.text(body, "examName"),
			findings = HisJson.text(body, "findings"),
			conclusion = HisJson.text(body, "conclusion"),
			reportTime = HisJson.parseInstant(HisJson.text(body, "reportTime")),
			reportDoctorId = HisJson.text(body, "reportDoctorId"),
			reportDoctorName = HisJson.text(body, "reportDoctorName"),
			sourceSystem = HisJson.text(body, "sourceSystem"),
			extProperties = null,
			reportImageUrl = HisJson.text(body, "reportImageUrl"),
			imageNo = HisJson.text(body, "imageNo"),
			actor = actor,
		)
		support.notifyPatient(cureNo, "EXAM")
		val base = if (created) HisApplySummary(created = 1) else HisApplySummary(updated = 1)
		return support.summaryWithVisitTrigger(
			base,
			action,
			cureNo,
			mapOf(
				"reportId" to reportId,
				"examCode" to HisJson.text(body, "examCode"),
				"examName" to HisJson.text(body, "examName"),
			),
		)
	}
}