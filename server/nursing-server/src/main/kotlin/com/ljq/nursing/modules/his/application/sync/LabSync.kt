package com.ljq.nursing.modules.his.application.sync

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.his.api.integration.CriticalActions
import com.ljq.his.api.integration.LabActions
import com.ljq.his.api.integration.SpecimenActions
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.application.BedsideSourceTypes
import com.ljq.nursing.modules.bedside.application.BedsideWorkKinds
import com.ljq.nursing.modules.bedside.application.BedsideWorkStatuses
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.critical.infra.CriticalValueJdbcRepository
import com.ljq.nursing.modules.his.application.HisApplySummary
import com.ljq.nursing.modules.his.application.HisTaskPayloadKeys
import com.ljq.nursing.modules.his.application.LabExamRequestFields
import com.ljq.nursing.modules.his.application.LabExamRequestStatuses
import com.ljq.nursing.modules.his.infra.HisClinicalInboundJdbcRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * 检验入站：申请 → 床旁标本采集作业 / 标本登记 / 报告 / 危急值（lmn_critical_value）。
 * 原 HisClinicalSyncService.applyLabRequest/applySpecimen/applyLabResult/applyLabCritical 拆分而来。
 */
@Service
class LabSync(
	private val clinical: HisClinicalInboundJdbcRepository,
	private val criticals: CriticalValueJdbcRepository,
	private val bedsideWorks: BedsideWorkJdbcRepository,
	private val mapper: ObjectMapper,
	private val support: HisSyncSupport,
) {
	/** 每次访问取当前时间：单例服务不得把审计时间冻结在启动时刻。 */
	private val actor: AuditActor
		get() = AuditActor(empNo = "HIS", name = "HIS同步")

	/**
	 * 检验申请 → 床旁 SPECIMEN（source_ref=requestId）。
	 * status=CANCELLED 取消未完成作业。
	 */
	@Transactional
	fun applyLabRequest(body: JsonNode, action: String = LabActions.REQUESTED): HisApplySummary {
		val requestId = HisJson.text(body, LabExamRequestFields.REQUEST_ID)
			?: throw BizException.badRequest("requestId 不能为空")
		if (LabExamRequestStatuses.isCancel(HisJson.text(body, LabExamRequestFields.STATUS))) {
			val cureNo = HisJson.text(body, "visitNo")?.trim()?.takeIf { it.isNotEmpty() }
				?: throw BizException.badRequest("cureNo 不能为空")
			var n = bedsideWorks.cancelBySourceExact(BedsideSourceTypes.HIS_EXEC, requestId, actor)
			// 报文若带医嘱号，补一条按医嘱号的取消路径（作业 payload 已落 hisOrderId）
			HisJson.text(body, "orderId")?.trim()?.takeIf { it.isNotEmpty() }?.let {
				n += bedsideWorks.cancelOpenHisExecByHisOrderId(it, actor)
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
		val itemName = HisJson.text(body, "itemName")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw BizException.badRequest("itemName 不能为空")
		val barcode = HisJson.text(body, HisTaskPayloadKeys.BARCODE)
		val planTime = HisJson.parseInstant(HisJson.text(body, "plannedExecTime"))
			?: throw BizException.badRequest("plannedExecTime 不能为空")
		// 申请携带医嘱号 → 回写 his_order.apply_no 建立关联（状态展示按 apply_no 定位的前提）
		HisJson.text(body, "orderId")?.trim()?.takeIf { it.isNotEmpty() }?.let {
			clinical.linkApplyNoToOrder(it, requestId, actor)
		}
		val payload = mapper.createObjectNode().apply {
			put(LabExamRequestFields.REQUEST_ID, requestId)
			put(HisTaskPayloadKeys.APPLY_NO, requestId)
			put(HisTaskPayloadKeys.EXEC_PLAN_ID, requestId)
			put(HisTaskPayloadKeys.ITEM_NAME, itemName)
			HisJson.text(body, "orderId")?.trim()?.takeIf { it.isNotEmpty() }?.let {
				put(HisTaskPayloadKeys.HIS_ORDER_ID, it)
			}
			if (!barcode.isNullOrBlank()) put(HisTaskPayloadKeys.BARCODE, barcode)
			HisJson.text(body, LabExamRequestFields.ITEM_CODE)?.let { put(LabExamRequestFields.ITEM_CODE, it) }
			// 标本类型为属性（血/尿/痰…），供采集页提示用对容器；非类别
			HisJson.text(body, "specimenType")?.let { put("specimenType", it) }
		}.toString()
		val firstAction = support.firstAction(BedsideWorkKinds.SPECIMEN)
		val upsert = bedsideWorks.upsert(
			BedsideWorkJdbcRepository.WorkInsert(
				category = BedsideWorkKinds.SPECIMEN,
				status = BedsideWorkStatuses.PENDING,
								currentAction = firstAction,
				cureNo = cureNo,
				patientId = visit.patientId,
				visitId = visit.visitId,
				wardCode = visit.wardCode,
				title = "检验采集 · $itemName".take(200),
				barcode = barcode,
				sourceType = BedsideSourceTypes.HIS_EXEC,
				sourceRefId = requestId,
				payload = payload,
				planTime = planTime,
				dueTime = planTime.plusSeconds(4 * 3600),
			),
			actor,
		)
		support.notifyTasks(cureNo, action)
		val base = when (upsert) {
			BedsideWorkJdbcRepository.UpsertResult.CREATED -> HisApplySummary(created = 1)
			BedsideWorkJdbcRepository.UpsertResult.UPDATED -> HisApplySummary(updated = 1)
			BedsideWorkJdbcRepository.UpsertResult.SKIPPED -> HisApplySummary(skipped = 1)
		}
		return base.withTrigger(
			support.triggerOf(
				action,
				visit,
				cureNo,
				mapOf("requestId" to requestId, "itemName" to itemName, "cancelled" to false),
			),
		)
	}

	/**
	 * 标本登记：补条码到同 requestId 标本采集作业；CANCELLED 取消；无作业则按 specimenId 建 SPECIMEN。
	 */
	@Transactional
	fun applySpecimen(body: JsonNode, action: String = SpecimenActions.REGISTERED): HisApplySummary {
		val specimenId = HisJson.text(body, LabExamRequestFields.SPECIMEN_ID)
			?: throw BizException.badRequest("specimenId 不能为空")
		val requestId = HisJson.text(body, LabExamRequestFields.REQUEST_ID)
		if (LabExamRequestStatuses.isCancel(HisJson.text(body, LabExamRequestFields.STATUS))) {
			val cureNo = HisJson.text(body, "visitNo")?.trim()?.takeIf { it.isNotEmpty() }
				?: throw BizException.badRequest("cureNo 不能为空")
			var n = bedsideWorks.cancelBySourceExact(BedsideSourceTypes.HIS_EXEC, specimenId, actor)
			if (!requestId.isNullOrBlank()) {
				n += bedsideWorks.cancelBySourceExact(BedsideSourceTypes.HIS_EXEC, requestId, actor)
			}
			support.notifyTasks(cureNo, action)
			return support.summaryWithVisitTrigger(
				if (n > 0) HisApplySummary(updated = n) else HisApplySummary(skipped = 1),
				action,
				cureNo,
				mapOf(
					"specimenId" to specimenId,
					"requestId" to requestId,
					"cancelled" to true,
					"statusOnly" to true,
				),
			)
		}
		val cureNo = HisJson.text(body, "visitNo")
			?: throw BizException.badRequest("cureNo 不能为空")
		val barcode = HisJson.text(body, HisTaskPayloadKeys.BARCODE)
		val ref = requestId?.takeIf { it.isNotBlank() } ?: specimenId
		val existing = bedsideWorks.findBySource(BedsideSourceTypes.HIS_EXEC, ref)
		if (existing != null && existing.category == BedsideWorkKinds.SPECIMEN && !barcode.isNullOrBlank()) {
			val root = try {
				mapper.readTree(existing.payload.orEmpty()) as? com.fasterxml.jackson.databind.node.ObjectNode
					?: mapper.createObjectNode()
			} catch (_: Exception) {
				mapper.createObjectNode()
			}
			root.put(HisTaskPayloadKeys.BARCODE, barcode)
			root.put(LabExamRequestFields.SPECIMEN_ID, specimenId)
			bedsideWorks.updateBarcodeAndPayload(existing.id, barcode, root.toString(), actor)
			support.notifyTasks(cureNo, action)
			return support.summaryWithVisitTrigger(
				HisApplySummary(updated = 1),
				action,
				cureNo,
				mapOf(
					"specimenId" to specimenId,
					"requestId" to requestId,
					"barcodeUpdated" to true,
				),
			)
		}
		val visit = support.visitSnapshot(cureNo)
			?: throw BizException.badRequest("就诊不存在或未同步：$cureNo")
		val itemName = HisJson.text(body, "itemName")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw BizException.badRequest("itemName 不能为空")
		val planTime = HisJson.parseInstant(HisJson.text(body, "plannedExecTime"))
			?: throw BizException.badRequest("plannedExecTime 不能为空")
		val payload = mapper.createObjectNode().apply {
			put(LabExamRequestFields.SPECIMEN_ID, specimenId)
			if (!requestId.isNullOrBlank()) {
				put(LabExamRequestFields.REQUEST_ID, requestId)
				put(HisTaskPayloadKeys.APPLY_NO, requestId)
				put(HisTaskPayloadKeys.EXEC_PLAN_ID, requestId)
			} else {
				put(HisTaskPayloadKeys.EXEC_PLAN_ID, specimenId)
			}
			put(HisTaskPayloadKeys.ITEM_NAME, itemName)
			if (!barcode.isNullOrBlank()) put(HisTaskPayloadKeys.BARCODE, barcode)
			HisJson.text(body, "specimenType")?.let { put("specimenType", it) }
		}.toString()
		val firstAction = support.firstAction(BedsideWorkKinds.SPECIMEN)
		val upsert = bedsideWorks.upsert(
			BedsideWorkJdbcRepository.WorkInsert(
				category = BedsideWorkKinds.SPECIMEN,
				status = BedsideWorkStatuses.PENDING,
								currentAction = firstAction,
				cureNo = cureNo,
				patientId = visit.patientId,
				visitId = visit.visitId,
				wardCode = visit.wardCode,
				title = "标本采集 · $itemName".take(200),
				barcode = barcode,
				sourceType = BedsideSourceTypes.HIS_EXEC,
				sourceRefId = ref,
				payload = payload,
				planTime = planTime,
				dueTime = planTime.plusSeconds(4 * 3600),
			),
			actor,
		)
		support.notifyTasks(cureNo, action)
		val base = when (upsert) {
			BedsideWorkJdbcRepository.UpsertResult.CREATED -> HisApplySummary(created = 1)
			BedsideWorkJdbcRepository.UpsertResult.UPDATED -> HisApplySummary(updated = 1)
			BedsideWorkJdbcRepository.UpsertResult.SKIPPED -> HisApplySummary(skipped = 1)
		}
		return base.withTrigger(
			support.triggerOf(
				action,
				visit,
				cureNo,
				mapOf("specimenId" to specimenId, "requestId" to requestId, "itemName" to itemName),
			),
		)
	}

	/**
	 * 检验申请状态变更（LAB_REQUEST_STATUS：报告状态 HIRP003 / 标本事件 HIRP011）。
	 * 按申请单号更新 his_order.apply_status 展示态；纯展示层，零出站、不建任务/作业。
	 */
	@Transactional
	fun applyLabRequestStatus(body: JsonNode, action: String = LabActions.REQUEST_STATUS_CHANGED): HisApplySummary =
		support.applyRequestStatus(body, action, "LAB", actor)

	@Transactional
	fun applyLabResult(body: JsonNode, action: String = LabActions.RESULT): HisApplySummary {
		val reportId = HisJson.text(body, "reportId")
			?: throw BizException.badRequest("reportId 不能为空")
		val cureNo = HisJson.text(body, "visitNo")
			?: throw BizException.badRequest("cureNo 不能为空")
		val created = clinical.upsertLabReport(
			reportId = reportId,
			cureNo = cureNo,
			applyNo = HisJson.text(body, "applyNo"),
			hisOrderId = HisJson.text(body, "orderId"),
			reportTime = HisJson.parseInstant(HisJson.text(body, "reportTime")),
			labDoctorId = HisJson.text(body, "labDoctorId"),
			labDoctorName = HisJson.text(body, "labDoctorName"),
			sourceSystem = HisJson.text(body, "sourceSystem"),
			sourceUrl = HisJson.text(body, "sourceUrl"),
			extProperties = null,
			actor = actor,
		)
		val itemsNode = body.path("items")
		// items 缺省 ≠ 无明细：仅带状态/更正的报文不得清空既有结果；
		// 只有显式数组（含空数组）才按整份替换语义覆盖明细。
		val items = if (itemsNode.isArray) {
			itemsNode.map { item ->
				HisClinicalInboundJdbcRepository.LabItemIn(
					itemCode = HisJson.text(item, "itemCode"),
					itemName = HisJson.text(item, "itemName"),
					resultValue = HisJson.textOrNumber(item, "resultValue"),
					resultUnit = HisJson.text(item, "resultUnit"),
					refRange = HisJson.text(item, "refRange"),
					abnormalFlag = HisJson.text(item, "abnormalFlag"),
				)
			}
		} else {
			null
		}
		if (items != null) clinical.replaceLabItems(reportId, items, actor)
		support.notifyPatient(cureNo, "LAB")
		val base = if (created) HisApplySummary(created = 1) else HisApplySummary(updated = 1)
		return support.summaryWithVisitTrigger(
			base,
			action,
			cureNo,
			mapOf("reportId" to reportId, "applyNo" to HisJson.text(body, "applyNo"), "itemCount" to items?.size),
		)
	}

	@Transactional
	fun applyLabCritical(
		body: JsonNode,
		action: String = CriticalActions.RAISED,
	): HisApplySummary {
		val criticalId = HisJson.text(body, "criticalId")
			?: throw BizException.badRequest("criticalId 不能为空")
		val cureNo = HisJson.text(body, "visitNo")
			?: throw BizException.badRequest("cureNo 不能为空")
		val visit = support.visitSnapshot(cureNo)
			?: throw BizException.badRequest("就诊不存在或未同步：$cureNo")
		val itemLabel = HisJson.text(body, "itemName")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw BizException.badRequest("itemName 不能为空")
		val reportTime = HisJson.parseInstant(HisJson.text(body, "reportTime"))
			?: throw BizException.badRequest("reportTime 不能为空")
		val kind = HisJson.text(body, "criticalKind")?.uppercase().let { if (it == "EXAM") "EXAM" else "LAB" }
		val payload = mapper.createObjectNode().apply {
			put(HisTaskPayloadKeys.CRITICAL_ID, criticalId)
			put(HisTaskPayloadKeys.CRITICAL_KIND, kind)
			HisJson.text(body, "itemName")?.let { put(HisTaskPayloadKeys.ITEM_NAME, it) }
			HisJson.text(body, "applyNo")?.let { put(HisTaskPayloadKeys.APPLY_NO, it) }
			HisJson.textOrNumber(body, "resultValue")?.let { put(HisTaskPayloadKeys.RESULT_VALUE, it) }
			HisJson.text(body, "resultUnit")?.let { put(HisTaskPayloadKeys.RESULT_UNIT, it) }
			HisJson.text(body, "criticalLevel")?.let { put(HisTaskPayloadKeys.CRITICAL_LEVEL, it) }
			HisJson.text(body, "notifyRemark")?.let { put(HisTaskPayloadKeys.NOTIFY_REMARK, it) }
		}.toString()
		val upsert = criticals.upsertExternal(
			CriticalValueJdbcRepository.CriticalInsert(
				criticalId = criticalId,
				kind = kind,
				patientId = visit.patientId,
				visitId = visit.visitId,
				cureNo = cureNo,
				wardCode = visit.wardCode,
				itemCode = HisJson.text(body, "itemCode"),
				itemName = itemLabel,
				resultValue = HisJson.textOrNumber(body, "resultValue"),
				resultUnit = HisJson.text(body, "resultUnit"),
				criticalLevel = HisJson.text(body, "criticalLevel"),
				applyNo = HisJson.text(body, "applyNo"),
				notifyRemark = HisJson.text(body, "notifyRemark"),
				reportTime = reportTime,
				dueTime = reportTime.plusSeconds(30 * 60),
				sourceEvent = action,
				payload = payload,
			),
			actor,
		)
		support.notifyTasks(cureNo, action)
		support.notifyPatient(cureNo, "LAB")
		val base = when (upsert) {
			CriticalValueJdbcRepository.UpsertResult.CREATED -> HisApplySummary(created = 1)
			CriticalValueJdbcRepository.UpsertResult.UPDATED -> HisApplySummary(updated = 1)
			CriticalValueJdbcRepository.UpsertResult.SKIPPED -> HisApplySummary(skipped = 1)
		}
		return base.withTrigger(
			support.triggerOf(
				action,
				visit,
				cureNo,
				mapOf(
					"criticalId" to criticalId,
					"criticalKind" to kind,
					"itemName" to HisJson.text(body, "itemName"),
					"resultValue" to HisJson.textOrNumber(body, "resultValue"),
					"criticalLevel" to HisJson.text(body, "criticalLevel"),
				),
			),
		)
	}

	/**
	 * 危急值作废（CRITICAL_CANCELLED / LI0041）：按 criticalId 作废危急值表。
	 * 未签收 → 未签收取消(2)；已签收 → 已执行作废(4)。通知型零出站；无匹配 skipped。
	 */
	@Transactional
	fun applyLabCriticalCancel(body: JsonNode, action: String = CriticalActions.CANCELLED): HisApplySummary {
		val criticalId = HisJson.text(body, "criticalId")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw BizException.badRequest("criticalId 不能为空")
		val n = criticals.cancelByCriticalId(criticalId, actor)
		val cureNo = HisJson.text(body, "visitNo")
		if (n > 0) support.notifyTasks(cureNo, action)
		val base = if (n > 0) HisApplySummary(updated = n) else HisApplySummary(skipped = 1)
		return support.summaryWithVisitTrigger(
			base,
			action,
			cureNo,
			mapOf("criticalId" to criticalId, "cancelled" to true),
		)
	}
}