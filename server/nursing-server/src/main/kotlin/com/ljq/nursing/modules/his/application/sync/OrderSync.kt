package com.ljq.nursing.modules.his.application.sync

import com.fasterxml.jackson.databind.JsonNode
import com.ljq.his.api.integration.OrderActions
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.application.BedsideSourceTypes
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.orderexec.domain.LongTempFlags
import com.ljq.nursing.modules.orderexec.domain.VisitAttrOrderClasses
import com.ljq.nursing.modules.his.application.HisApplySummary
import com.ljq.nursing.modules.his.application.sync.execution.ExecutionPlanSync
import com.ljq.nursing.modules.his.infra.HisClinicalInboundJdbcRepository
import com.ljq.nursing.modules.metadata.domain.NurseLevelCodes
import com.ljq.nursing.modules.nursetask.application.NurseTaskSourceTypes
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import com.ljq.nursing.modules.orderexec.infra.HisOrderJdbcRepository
import com.ljq.nursing.modules.orderexec.domain.HisOrderStatuses
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

/**
 * 医嘱入站；执行计划与输液成组 helper 已拆至 [ExecutionPlanSync]。
 * 事务由门面 apply 入口开启，这里 REQUIRED 加入；独立调用亦自带事务。
 */
@Service
class OrderSync(
	private val clinical: HisClinicalInboundJdbcRepository,
	private val tasks: NurseTaskJdbcRepository,
	private val bedsideWorks: BedsideWorkJdbcRepository,
	private val orders: HisOrderJdbcRepository,
	private val executionPlans: ExecutionPlanSync,
	private val support: HisSyncSupport,
) {
	/** 每次访问取当前时间：单例服务不得把审计时间冻结在启动时刻。 */
	private val actor: AuditActor
		get() = AuditActor(empNo = "HIS", name = "HIS同步")
	@Transactional
	fun applyOrder(
		body: JsonNode,
		action: String = OrderActions.CREATED,
	): HisApplySummary {
		val hisOrderId = HisJson.text(body, "orderId")
			?: throw BizException.badRequest("orderId 不能为空")
		val orderStatusRaw = HisJson.text(body, "orderStatus")
		val closeStatus = HisOrderStatuses.closeStatusOrNull(orderStatusRaw)
		// 院端停/作废常只推医嘱号+状态：已有镜像则只改状态并取消开放执行，保留开立快照
		if (closeStatus != null) {
			val cureFromDb = clinical.findOrderCureNo(hisOrderId)
			if (cureFromDb != null) {
				clinical.updateOrderStatus(hisOrderId, closeStatus, actor)
				val cureNo = HisJson.text(body, "visitNo")?.trim()?.takeIf { it.isNotEmpty() } ?: cureFromDb
				var cancelledTasks = tasks.cancelOpenHisExecByHisOrderId(hisOrderId, actor) +
					bedsideWorks.cancelOpenHisExecByHisOrderId(hisOrderId, actor) +
					// 检验/检查作业只带申请单号（payload 无 hisOrderId），按申请单号一并取消；与全量 upsert 分支同口径
					cancelByApplyNo(body = body, hisOrderId = hisOrderId) +
					executionPlans.removeComboInfusionMember(execPlanId = null, hisOrderId = hisOrderId, cureNo = cureNo)
				val cancelledBloodBags = support.cancelBloodByOrder(hisOrderId, cureNo)
				if (cancelledTasks > 0) {
					support.notifyTasks(cureNo, action)
				}
				support.notifyPatient(cureNo, "ORDER")
				return support.summaryWithVisitTrigger(
					HisApplySummary(updated = 1, disabled = cancelledTasks + cancelledBloodBags),
					action,
					cureNo,
					mapOf(
						"hisOrderId" to hisOrderId,
						"orderStatus" to closeStatus,
						"statusOnly" to true,
						"cancelledTasks" to cancelledTasks,
						"cancelledBloodBags" to cancelledBloodBags,
					),
				)
			}
		}

		val cureNo = HisJson.text(body, "visitNo")
			?: throw BizException.badRequest("cureNo 不能为空")
		val orderClass = HisJson.text(body, "orderClass")
			?: throw BizException.badRequest("orderClass 不能为空")

		if (VisitAttrOrderClasses.isVisitAttr(orderClass)) {
			clinical.deleteOrder(hisOrderId)
			val upper = orderClass.trim().uppercase()
			if (upper == "DIET") {
				val dietCode = HisJson.text(body, "itemCode")
				val dietName = HisJson.text(body, "itemName")
				if (!dietCode.isNullOrBlank() || !dietName.isNullOrBlank()) {
					clinical.updateVisitDiet(cureNo, dietCode, dietName, actor)
					support.notifyPatient(cureNo, "DIET")
					return support.summaryWithVisitTrigger(
						HisApplySummary(updated = 1),
						action,
						cureNo,
						mapOf(
							"hisOrderId" to hisOrderId,
							"orderClass" to orderClass,
							"visitAttr" to "DIET",
							"dietCode" to dietCode,
							"dietName" to dietName,
						),
					)
				}
				return HisApplySummary(skipped = 1)
			}
			// 等级码须已由 adapter 写成 SPECIAL|I|II|III（只认 itemCode）
			val level = NurseLevelCodes.canonicalOrNull(HisJson.text(body, "itemCode"))
			if (!level.isNullOrBlank()) {
				clinical.updateVisitNurseLevel(cureNo, level, actor)
				support.notifyPatient(cureNo, "NURSE_LEVEL")
				return support.summaryWithVisitTrigger(
					HisApplySummary(updated = 1),
					action,
					cureNo,
					mapOf(
						"hisOrderId" to hisOrderId,
						"orderClass" to orderClass,
						"visitAttr" to "NURSE_LEVEL",
						"nurseLevel" to level,
					),
				)
			}
			return HisApplySummary(skipped = 1)
		}

		val longTempFlag = LongTempFlags.canonicalOrNull(HisJson.text(body, "longTempFlag"))
			?: throw BizException.badRequest("longTempFlag 须为 LONG 或 TEMP")
		val orderTime = HisJson.parseInstant(HisJson.text(body, "orderTime"))
			?: throw BizException.badRequest("orderTime 不能为空")

		val orderStatus = closeStatus ?: orderStatusRaw
		val created = clinical.upsertOrder(
			hisOrderId = hisOrderId,
			comboId = HisJson.text(body, "comboId"),
			comboSeq = HisJson.intOrNull(body, "comboSeq"),
			recipeId = HisJson.text(body, "recipeId"),
			recipeSeq = HisJson.text(body, "recipeSeq"),
			patientId = HisJson.text(body, "patientId"),
			hisVisitId = HisJson.text(body, "visitId"),
			cureNo = cureNo,
			orderClass = orderClass,
			longTempFlag = longTempFlag,
			orderControl = HisJson.text(body, "orderControl"),
			orderStatus = orderStatus,
			itemCode = HisJson.text(body, "itemCode"),
			itemName = HisJson.text(body, "itemName"),
			dose = HisJson.textOrNumber(body, "dose"),
			doseUnit = HisJson.text(body, "doseUnit"),
			freqCode = HisJson.text(body, "freqCode"),
			freqName = HisJson.text(body, "freqName"),
			routeCode = HisJson.text(body, "routeCode"),
			routeName = HisJson.text(body, "routeName"),
			startTime = HisJson.parseInstant(HisJson.text(body, "startTime")),
			stopTime = HisJson.parseInstant(HisJson.text(body, "stopTime")),
			orderTime = orderTime,
			verifyTime = HisJson.parseInstant(HisJson.text(body, "verifyTime")),
			doctorId = HisJson.text(body, "doctorId"),
			doctorName = HisJson.text(body, "doctorName"),
			verifyNurseId = HisJson.text(body, "verifyNurseId"),
			verifyNurseName = HisJson.text(body, "verifyNurseName"),
			applyNo = HisJson.text(body, "applyNo"),
			specimenType = HisJson.text(body, "specimenType"),
			bloodComponent = HisJson.text(body, "bloodComponent"),
			skinTestRequired = HisJson.boolOrNull(body, "skinTestRequired"),
			skinTestResult = HisJson.text(body, "skinTestResult"),
			qty = HisJson.decimal(body, "qty"),
			qtyUnit = HisJson.text(body, "qtyUnit"),
			remark = HisJson.text(body, "remark"),
			extProperties = null,
			hisSyncTime = Instant.now(),
			actor = actor,
		)
		HisJson.text(body, "pharmReviewStatus")?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }?.let { pharm ->
			orders.updatePharmReviewStatus(hisOrderId, pharm, actor)
		}
		var cancelledTasks = 0
		var cancelledBloodBags = 0
		val st = orderStatus?.trim()?.uppercase().orEmpty()
		if (st == "STOPPED" || st == "CANCELLED" || st == "DC" || st == "VOID") {
			// 非成组：按根 hisOrderId 整单取消；成组：只剥该行成员（见 removeComboInfusionMember）
			cancelledTasks = tasks.cancelOpenHisExecByHisOrderId(hisOrderId, actor) +
				bedsideWorks.cancelOpenHisExecByHisOrderId(hisOrderId, actor) +
				cancelByApplyNo(body = body, hisOrderId = hisOrderId) +
				executionPlans.removeComboInfusionMember(execPlanId = null, hisOrderId = hisOrderId, cureNo = cureNo)
			cancelledBloodBags = support.cancelBloodByOrder(hisOrderId, cureNo)
			if (cancelledTasks > 0) {
				support.notifyTasks(cureNo, action)
			}
		}
		support.notifyPatient(cureNo, "ORDER")
		val base = if (created) {
			HisApplySummary(created = 1, disabled = cancelledTasks + cancelledBloodBags)
		} else {
			HisApplySummary(updated = 1, disabled = cancelledTasks + cancelledBloodBags)
		}
		return support.summaryWithVisitTrigger(
			base,
			action,
			cureNo,
			mapOf(
				"hisOrderId" to hisOrderId,
				"orderClass" to orderClass,
				"orderStatus" to orderStatus,
				"itemCode" to HisJson.text(body, "itemCode"),
				"itemName" to HisJson.text(body, "itemName"),
				"longTempFlag" to longTempFlag,
				"skinTestRequired" to HisJson.boolOrNull(body, "skinTestRequired"),
				"cancelledTasks" to cancelledTasks,
				"cancelledBloodBags" to cancelledBloodBags,
			),
		)
	}

	/**
	 * 停嘱/作废时按申请单号取消检验/检查的作业与待办。
	 * 这类作业建单时 source_ref 用的是 requestId/applyNo（payload 无 hisOrderId），
	 * 只按医嘱号取消会留下僵尸待办；报文没带 applyNo 时回查医嘱镜像。
	 * statusOnly（只推医嘱号+状态）与全量 upsert 两条路径共用，避免行为分叉。
	 */
	private fun cancelByApplyNo(body: JsonNode, hisOrderId: String): Int {
		val applyNo = HisJson.text(body, "applyNo")?.trim()?.takeIf { it.isNotEmpty() }
			?: orders.findApplyNoById(hisOrderId)
		return applyNo?.let {
			tasks.cancelBySourceExact(NurseTaskSourceTypes.HIS_EXEC, it, actor) +
				bedsideWorks.cancelBySourceExact(BedsideSourceTypes.HIS_EXEC, it, actor)
		} ?: 0
	}

}
