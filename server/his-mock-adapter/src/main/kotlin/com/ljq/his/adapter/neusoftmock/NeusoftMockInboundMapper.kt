package com.ljq.his.adapter.neusoftmock

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.his.api.integration.AllergyActions
import com.ljq.his.api.integration.BloodActions
import com.ljq.his.api.integration.CriticalActions
import com.ljq.his.api.integration.CustomActions
import com.ljq.his.api.integration.DiagnosisActions
import com.ljq.his.api.integration.ExamActions
import com.ljq.his.api.integration.ExecutionActions
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.IntegrationPayload
import com.ljq.his.api.integration.IsolationActions
import com.ljq.his.api.integration.LabActions
import com.ljq.his.api.integration.NursingTaskActions
import com.ljq.his.api.integration.OrderActions
import com.ljq.his.api.integration.OrgActions
import com.ljq.his.api.integration.SpecimenActions
import com.ljq.his.api.integration.SurgeryActions
import com.ljq.his.api.integration.VisitActions

/**
 * 联调包：neusoft_mock 风格 JSON 信封 → 护理标准 [IntegrationMessage]。
 * 信封只认：`action` + `message` + `eventId`（`hospitalCode` 可缺省走配置）。
 * 厂家字段 → 护理字段为**单键映射**（如 inpatientNo→cureNo、orderId→hisOrderId）；禁止同义多键互备。
 */
class NeusoftMockInboundMapper(
	private val mapper: ObjectMapper,
	private val defaultHospitalCode: String,
) {
	private val integrationMessages = NeusoftIntegrationMessageFactory(mapper)
	fun map(root: JsonNode, headerHospital: String?): List<IntegrationMessage<IntegrationPayload>> {
		val action = text(root, "action")?.trim().orEmpty()
		if (action.isEmpty()) {
			throw IllegalArgumentException("缺少 action")
		}
		val src = root.path("message").takeIf { !it.isMissingNode && !it.isNull }
			?: throw IllegalArgumentException("缺少 message")
		val eventId = text(root, "eventId")?.trim()?.ifBlank { null }
			?: throw IllegalArgumentException("缺少 eventId")
		val hospital = text(root, "hospitalCode")?.trim()?.ifBlank { null }
			?: headerHospital?.trim()?.ifBlank { null }
			?: defaultHospitalCode.trim().ifBlank { null }

		return when (action) {
			"createMedicalVisit", "createAdmissions", "createInpatientVisitEvent" ->
				listOf(event(eventId, VisitActions.ADMITTED, hospital, action, patientVisitMessage(src)))
			"updateMedicalVisit", "createTransferDoctor" ->
				listOf(event(eventId, if (action == "createTransferDoctor") VisitActions.BED_CHANGED else VisitActions.INFO_UPDATED, hospital, action, patientVisitMessage(src)))
			"createTransferDeptIn", "createTransferBed" ->
				listOf(event(eventId, VisitActions.TRANSFERRED, hospital, action, transferMessage(src)))
			// 转科转出属"变更前通知"：标准层为独立事件码；报文不带 visit 可写块，护理只发内部事件不落库
			"createTransferDeptOut" ->
				listOf(event(eventId, VisitActions.TRANSFER_OUT_NOTIFIED, hospital, action, transferNoticeMessage(src)))
			"deleteTransferDeptOut" ->
				listOf(
					event(
						eventId,
						VisitActions.TRANSFER_CANCELLED,
						hospital,
						action,
						transferCancelMessage(src),
					),
				)
			"deleteAdmissions", "deleteMedicalVisit", "cancleAdmissions" ->
				listOf(
					event(
						eventId,
						VisitActions.ADMISSION_CANCELLED,
						hospital,
						action,
						admitCancelMessage(src),
					),
				)
			"createDischargedInfo", "createNoFeeDischargedInfo" ->
				listOf(event(eventId, if (action == "createNoFeeDischargedInfo") VisitActions.NO_FEE_DISCHARGED else VisitActions.DISCHARGED, hospital, action, dischargeMessage(src)))
			"deleteDischargedInfo" ->
				listOf(event(eventId, VisitActions.DISCHARGE_CANCELLED, hospital, action, dischargeCancelMessage(src)))
			"createOrder", "updateOrder", "stopOrder", "cancleOrder" ->
				mapOrderEvents(eventId, hospital, action, src)
			"createOrderExecuteForm", "cancleOrderExecuteForm" ->
				listOf(
					event(
						eventId,
						if (action == "cancleOrderExecuteForm") ExecutionActions.PLAN_VOIDED else ExecutionActions.PLAN_CREATED,
						hospital,
						action,
						execPlanMessage(src, action),
					),
				)
			"createLabRequest", "updateLabRequest" ->
				listOf(event(eventId, if (action == "updateLabRequest") LabActions.REQUEST_UPDATED else LabActions.REQUESTED, hospital, action, labRequestMessage(src, action)))
			"createSpecimen" ->
				listOf(event(eventId, SpecimenActions.REGISTERED, hospital, action, specimenMessage(src)))
			"createExamRequest" ->
				listOf(event(eventId, ExamActions.REQUESTED, hospital, action, examRequestMessage(src)))
			// 检查申请状态变更（CU0056 / HIRP012）：只更新申请展示态，不建任务/作业
			"updateExamRequest", "createExamRequestEvent" ->
				listOf(event(eventId, ExamActions.REQUEST_STATUS_CHANGED, hospital, action, examRequestStatusMessage(src)))
			// 检验报告状态（LI0044 / HIRP003）与标本事件（LI0038 / HIRP011）：归一为检验申请展示态
			"updateLabReportStatus", "createSpecimenEvent" ->
				listOf(event(eventId, LabActions.REQUEST_STATUS_CHANGED, hospital, action, labRequestStatusMessage(src, action)))
			"createLabCrisis", "createExaminationCrisis" ->
				listOf(
					event(
						eventId,
						CriticalActions.RAISED,
						hospital,
						action,
						criticalMessage(src, action),
					),
				)
			// 危急值作废（LI0041）：取消对应开放通知任务，零出站
			"deleteLabCrisis", "deleteExaminationCrisis" ->
				listOf(
					event(
						eventId,
						CriticalActions.CANCELLED,
						hospital,
						action,
						criticalCancelMessage(src, action),
					),
				)
			"createCommonLabReport", "createLabReportEvent" ->
				listOf(event(eventId, LabActions.REPORT_RELEASED, hospital, action, labResultMessage(src)))
			"createExaminationReport", "createExamReportEvent" ->
				listOf(event(eventId, ExamActions.REPORT_RELEASED, hospital, action, examResultMessage(src)))
			"createAllergy", "updateAllergy" ->
				listOf(event(eventId, if (action == "createAllergy") AllergyActions.RECORDED else AllergyActions.CORRECTED, hospital, action, allergyMessage(src)))
			"createIsolation", "updateIsolation" -> {
				val message = isolationMessage(src)
				val isolationAction = when {
					message["isolationFlag"] == false -> IsolationActions.ENDED
					action == "createIsolation" -> IsolationActions.STARTED
					else -> IsolationActions.UPDATED
				}
				listOf(event(eventId, isolationAction, hospital, action, message))
			}
			"createPatientDiagnosis" ->
				listOf(event(eventId, DiagnosisActions.RECORDED, hospital, action, diagnosisMessage(src)))
			"createOperationPlan", "cancleOperationPlan" -> {
				val message = surgeryMessage(src, action)
				val surgeryAction = when (message["status"]) {
					"CANCELLED" -> SurgeryActions.CANCELLED
					"IN_PROGRESS" -> SurgeryActions.STARTED
					"COMPLETED" -> SurgeryActions.COMPLETED
					else -> SurgeryActions.SCHEDULED
				}
				listOf(event(eventId, surgeryAction, hospital, action, message))
			}
			"createBloodIssue" ->
				listOf(event(eventId, BloodActions.ISSUED, hospital, action, bloodIssueMessage(src)))
			"createBloodTask" ->
				listOf(event(eventId, BloodActions.TASK_ASSIGNED, hospital, action, bloodTaskMessage(src)))
			// HIS 下发护理任务（联调自定 action）→ 通用通知类 HIS_TASK：护理幂等进任务，无回写
			"createNurseTask" ->
				listOf(event(eventId, NursingTaskActions.ASSIGNED, hospital, action, nurseTaskMessage(src)))
			// 康复计划通知（联调自定 NI0002）→ CUSTOM 长尾通道：不落业务表，仅护理规则监听
			"createRehabNotice" ->
				listOf(event(eventId, CustomActions.REHAB_NOTICE, hospital, action, rehabNoticeMessage(src)))
			"createDepartment", "updateDepartment" ->
				dictSyncEvents(eventId, hospital, action, src)
			"createPractitioner", "updatePractitioner" ->
				employeeEvents(eventId, hospital, action, src)
			else -> throw IllegalArgumentException("未支持的 HIS 模拟器 action: $action")
		}
	}

	private fun event(
		eventId: String,
		action: String,
		hospital: String?,
		_vendorAction: String,
		message: Map<String, Any?>,
	): IntegrationMessage<IntegrationPayload> = integrationMessages.create(
		eventId = eventId,
		category = categoryOf(action),
		action = action,
		hospitalCode = hospital,
		message = message,
	)

	private fun categoryOf(action: String): String = when (action) {
		OrgActions.UNIT_REGISTERED, OrgActions.UNIT_UPDATED, OrgActions.STAFF_REGISTERED,
		OrgActions.STAFF_UPDATED, OrgActions.DICT_SNAPSHOT_SYNCED,
		-> IntegrationCategories.ORG
		ExecutionActions.PLAN_CREATED, ExecutionActions.PLAN_UPDATED, ExecutionActions.PLAN_RESCHEDULED,
		ExecutionActions.PLAN_CANCELLED, ExecutionActions.PLAN_VOIDED,
		-> IntegrationCategories.EXECUTION
		NursingTaskActions.ASSIGNED, NursingTaskActions.UPDATED, NursingTaskActions.CANCELLED,
		-> IntegrationCategories.NURSING_TASK
		else -> action.substringBefore('_')
	}

	private fun patientVisitMessage(src: JsonNode): Map<String, Any?> {
		val cureNo = requireInpatientNo(src, "PATIENT_VISIT")
		val status = text(src, "status") ?: throw IllegalArgumentException("就诊报文须带 status")
		val diagnosis = text(src, "diagnosis")
		val nurseLevel = NeusoftMockCanonical.nurseLevel(text(src, "nurseLevel"))
		return mapOf(
			"cureNo" to cureNo,
			"patient" to mapOf(
				"patientId" to text(src, "patientId"),
				"patientName" to text(src, "patientName"),
				"genderName" to text(src, "genderName"),
				"genderCode" to text(src, "genderCode"),
				"medicalRecordNo" to text(src, "medicalRecordNo"),
				"birthDate" to text(src, "birthDate"),
				"ageText" to text(src, "ageText"),
				"phone" to text(src, "phone"),
				"idCardNo" to text(src, "idCardNo"),
				"allergyText" to text(src, "allergyText"),
			),
			"visit" to visitLocateFields(src) + mapOf(
				"cureNo" to cureNo,
				"hisVisitId" to text(src, "visitId"),
				"visitId" to text(src, "visitId"),
				"wardCode" to text(src, "wardCode"),
				"wardName" to text(src, "wardName"),
				"bedNo" to text(src, "bedNo"),
				"deptCode" to text(src, "deptCode"),
				"deptName" to text(src, "deptName"),
				"roomNo" to text(src, "roomNo"),
				"status" to status,
				"nurseLevel" to nurseLevel,
				"diagnosis" to diagnosis,
				"diagnosisCode" to text(src, "diagnosisCode"),
				"admitTime" to text(src, "admitTime"),
				"wardInTime" to text(src, "wardInTime"),
				"insuranceType" to text(src, "insuranceType"),
				"admitSource" to text(src, "admitSource"),
				"dangerLevel" to NeusoftMockCanonical.dangerLevel(text(src, "dangerLevel")),
				"dietCode" to text(src, "dietCode"),
				"dietName" to text(src, "dietName"),
			),
			"staff" to visitStaff(src),
		)
	}

	/**
	 * 取消出院：复用就诊形状回写在院字段，并带显式清空标记 clearOutTime——
	 * 就诊更新走 COALESCE 无法表达「置 NULL」，须由 SyncService 独立 UPDATE 清 out_time（01-H4）。
	 */
	private fun dischargeCancelMessage(src: JsonNode): Map<String, Any?> {
		val base = patientVisitMessage(src)
		@Suppress("UNCHECKED_CAST")
		val visit = base["visit"] as Map<String, Any?>
		return base + ("visit" to (visit + ("clearOutTime" to true)))
	}

	/** 取消入院：SyncService 读顶层/visit.cureNo + patient.patientId。 */
	private fun admitCancelMessage(src: JsonNode): Map<String, Any?> {
		val cureNo = requireInpatientNo(src, "PATIENT_ADMIT_CANCEL")
		return mapOf(
			"cureNo" to cureNo,
			"patient" to mapOf(
				"patientId" to text(src, "patientId"),
				"patientName" to text(src, "patientName"),
			),
			"visit" to visitLocateFields(src) + mapOf(
				"cureNo" to cureNo,
				"hisVisitId" to text(src, "visitId"),
				"visitId" to text(src, "visitId"),
				"patientId" to text(src, "patientId"),
				"status" to "CANCEL_WARD_IN",
			),
		)
	}

	private fun transferMessage(src: JsonNode): Map<String, Any?> {
		val cureNo = requireInpatientNo(src, "PATIENT_TRANSFER")
		return mapOf(
			"cureNo" to cureNo,
			"patientId" to text(src, "patientId"),
			"wardCode" to text(src, "toWardCode"),
			"bedNo" to text(src, "toBedNo"),
			"deptCode" to text(src, "toDeptCode"),
			"deptName" to text(src, "toDeptName"),
			"wardName" to text(src, "toWardName"),
			"status" to "TRANSFER",
			"transferredAt" to (text(src, "transferredAt") ?: text(src, "transferTime")),
			"from" to mapOf(
				"wardCode" to text(src, "fromWardCode"),
				"bedNo" to text(src, "fromBedNo"),
				"deptCode" to text(src, "fromDeptCode"),
			),
			"to" to mapOf(
				"wardCode" to text(src, "toWardCode"),
				"bedNo" to text(src, "toBedNo"),
				"deptCode" to text(src, "toDeptCode"),
				"deptName" to text(src, "toDeptName"),
			),
			"patient" to mapOf(
				"patientId" to text(src, "patientId"),
				"patientName" to text(src, "patientName"),
				"genderName" to text(src, "genderName"),
			),
			"visit" to visitLocateFields(src) + mapOf(
				"cureNo" to cureNo,
				"hisVisitId" to text(src, "visitId"),
				"visitId" to text(src, "visitId"),
				"patientId" to text(src, "patientId"),
				"wardCode" to text(src, "toWardCode"),
				"wardName" to text(src, "toWardName"),
				"bedNo" to text(src, "toBedNo"),
				"deptCode" to text(src, "toDeptCode"),
				"deptName" to text(src, "toDeptName"),
				"status" to "TRANSFER",
				"nurseLevel" to NeusoftMockCanonical.nurseLevel(text(src, "nurseLevel")),
			),
		)
	}

	/**
	 * 转科通知（createTransferDeptOut → PATIENT_TRANSFER_OUT）：变更前事件，**不带 visit 可写块**，
	 * 只携带 from/to 上下文供护理内部事件（规则订阅生成迎接/备床任务），不落就诊数据。
	 */
	private fun transferNoticeMessage(src: JsonNode): Map<String, Any?> {
		val cureNo = requireInpatientNo(src, "PATIENT_TRANSFER_OUT")
		return mapOf(
			"cureNo" to cureNo,
			"patientId" to text(src, "patientId"),
			"patient" to mapOf(
				"patientId" to text(src, "patientId"),
				"patientName" to text(src, "patientName"),
				"genderName" to text(src, "genderName"),
				"medicalRecordNo" to text(src, "medicalRecordNo"),
			),
			"from" to mapOf(
				"wardCode" to text(src, "fromWardCode"),
				"bedNo" to text(src, "fromBedNo"),
				"deptCode" to text(src, "fromDeptCode"),
			),
			"to" to mapOf(
				"wardCode" to text(src, "toWardCode"),
				"bedNo" to text(src, "toBedNo"),
				"deptCode" to text(src, "toDeptCode"),
				"deptName" to text(src, "toDeptName"),
			),
		)
	}

	/** 取消转科：用 from*（转出前）回填当前床位/病区，供 PATIENT_TRANSFER_CANCEL → 统一入口。 */
	private fun transferCancelMessage(src: JsonNode): Map<String, Any?> {
		val cureNo = requireInpatientNo(src, "PATIENT_TRANSFER_CANCEL")
		val ward = text(src, "fromWardCode")
		val bed = text(src, "fromBedNo")
		val dept = text(src, "fromDeptCode")
		val deptName = text(src, "fromDeptName")
		val wardName = text(src, "fromWardName")
		return mapOf(
			"cureNo" to cureNo,
			"status" to "IN",
			"wardCode" to ward,
			"bedNo" to bed,
			"deptCode" to dept,
			"deptName" to deptName,
			"wardName" to wardName,
			"patient" to mapOf(
				"patientId" to text(src, "patientId"),
				"patientName" to text(src, "patientName"),
				"genderName" to text(src, "genderName"),
				"medicalRecordNo" to text(src, "medicalRecordNo"),
			),
			"visit" to visitLocateFields(src) + mapOf(
				"cureNo" to cureNo,
				"hisVisitId" to text(src, "visitId"),
				"visitId" to text(src, "visitId"),
				"patientId" to text(src, "patientId"),
				"wardCode" to ward,
				"wardName" to wardName,
				"bedNo" to bed,
				"deptCode" to dept,
				"deptName" to deptName,
				"status" to "IN",
				"nurseLevel" to NeusoftMockCanonical.nurseLevel(text(src, "nurseLevel")),
			),
		)
	}

	private fun dischargeMessage(src: JsonNode): Map<String, Any?> {
		val cureNo = requireInpatientNo(src, "PATIENT_DISCHARGE")
		return mapOf(
			"cureNo" to cureNo,
			"patientId" to text(src, "patientId"),
			"status" to "OUT",
			"patient" to mapOf(
				"patientId" to text(src, "patientId"),
				"patientName" to text(src, "patientName"),
			),
			"visit" to visitLocateFields(src) + mapOf(
				"cureNo" to cureNo,
				"hisVisitId" to text(src, "visitId"),
				"visitId" to text(src, "visitId"),
				"status" to "OUT",
				"dischargeTime" to text(src, "dischargeTime"),
				"wardCode" to text(src, "wardCode"),
				"bedNo" to text(src, "bedNo"),
				"deptCode" to text(src, "deptCode"),
			),
		)
	}

	private fun visitStaff(src: JsonNode): List<Map<String, Any?>> {
		val node = src.path("staff")
		if (node.isArray && node.size() > 0) {
			return node.mapNotNull { n ->
				val raw = text(n, "role")?.uppercase() ?: return@mapNotNull null
				val role = when {
					raw.contains("DOC") -> "DOCTOR"
					raw.contains("NUR") -> "NURSE"
					else -> raw
				}
				mapOf(
					"role" to role,
					"staffId" to text(n, "staffId"),
					"staffName" to text(n, "staffName"),
				)
			}
		}
		val out = ArrayList<Map<String, Any?>>()
		text(src, "doctorCode")?.let { code ->
			out += mapOf(
				"role" to "DOCTOR",
				"staffId" to code,
				"staffName" to text(src, "doctorName"),
			)
		}
		text(src, "nurseCode")?.let { code ->
			out += mapOf(
				"role" to "NURSE",
				"staffId" to code,
				"staffName" to text(src, "nurseName"),
			)
		}
		return out
	}

	/** 出站定位字段进标准 visit。 */
	private fun visitLocateFields(src: JsonNode): Map<String, Any?> = buildMap {
		putIfNotBlank("visitSqNo", text(src, "visitSqNo"))
		putIfNotBlank("visitTypeCode", text(src, "visitTypeCode"))
		putIfNotBlank("visitTypeName", text(src, "visitTypeName"))
	}

	private fun mapOrderEvents(
		eventId: String,
		hospital: String?,
		action: String,
		src: JsonNode,
	): List<IntegrationMessage<IntegrationPayload>> {
		val arr = src.path("orders")
		if (arr.isArray && arr.size() > 0) {
			return arr.mapIndexed { i, line ->
				val oid = text(line, "orderId") ?: text(src, "orderId")
					?: throw IllegalArgumentException("orders[] 第${i + 1}行缺少 orderId，拒收")
				val message = orderMessage(src, action, line)
				event(
					if (arr.size() == 1) eventId else "$eventId:$oid",
					standardOrderAction(action, message),
					hospital,
					action,
					message,
				)
			}
		}
		val message = orderMessage(src, action, src)
		return listOf(event(eventId, standardOrderAction(action, message), hospital, action, message))
	}

	private fun standardOrderAction(vendorAction: String, message: Map<String, Any?>): String = when (vendorAction) {
		"createOrder" -> OrderActions.CREATED
		"stopOrder" -> OrderActions.STOPPED
		"cancleOrder" -> OrderActions.VOIDED
		else -> if (message["orderStatus"] == "VERIFIED") OrderActions.VERIFIED else OrderActions.CLINICAL_UPDATED
	}

	private fun orderMessage(src: JsonNode, action: String, line: JsonNode): Map<String, Any?> {
		fun t(key: String) = text(line, key) ?: text(src, key)
		val rawOrderClass = t("orderClass")
		val st = NeusoftMockCanonical.orderStatus(t("orderStatus"), action)
		// 停/作废可只带医嘱号+状态（护理侧对已有镜像只改状态）；开立/变更仍须契约字段
		val statusOnlyClose = action == "stopOrder" || action == "cancleOrder" ||
			st in setOf("STOPPED", "CANCELLED")
		val orderClass: String? = if (rawOrderClass.isNullOrBlank() && statusOnlyClose) {
			null
		} else {
			NeusoftMockCanonical.orderClass(rawOrderClass)
		}
		var itemCode = t("itemCode")
		var itemName = t("itemName")
		if (orderClass == "NURSE_LEVEL") {
			val level = NeusoftMockCanonical.nurseLevel(itemCode) ?: NeusoftMockCanonical.nurseLevel(itemName)
			if (level != null) {
				itemCode = level
				itemName = itemName ?: level
			}
		}
		val visitAttr = orderClass.equals("DIET", ignoreCase = true) ||
			orderClass.equals("NURSE_LEVEL", ignoreCase = true)
		val longTempFlag = t("longTempFlag")
		val orderTime = t("orderTime")
		if (!visitAttr && !statusOnlyClose) {
			val lt = longTempFlag?.trim()?.uppercase()
			if (lt != "LONG" && lt != "TEMP") {
				throw IllegalArgumentException("ORDER_UPSERT 非属性医嘱须带 longTempFlag=LONG|TEMP（orderId=${t("orderId")}）")
			}
			if (orderTime.isNullOrBlank()) {
				throw IllegalArgumentException("ORDER_UPSERT 非属性医嘱须带 orderTime（orderId=${t("orderId")}）")
			}
		}
		val cureNo = text(line, "inpatientNo") ?: text(src, "inpatientNo")
		if (cureNo.isNullOrBlank() && !statusOnlyClose) {
			throw IllegalArgumentException("ORDER_UPSERT 须带 inpatientNo")
		}
		return mapOf(
			"hisOrderId" to t("orderId"),
			"cureNo" to cureNo,
			"patientId" to t("patientId"),
			"hisVisitId" to t("visitId"),
			"orderClass" to orderClass,
			"orderStatus" to st,
			"comboId" to t("comboNo"),
			"comboSeq" to (intOrNull(line, "comboSeq") ?: intOrNull(src, "comboSeq")),
			"recipeId" to t("recipeNo"),
			"recipeSeq" to t("recipeSeq"),
			"itemCode" to itemCode,
			"itemName" to itemName,
			"dose" to t("dose"),
			"doseUnit" to t("doseUnit"),
			"freqCode" to t("freqCode"),
			"freqName" to t("freqName"),
			"routeCode" to t("routeCode"),
			"routeName" to t("routeName"),
			"skinTestRequired" to (boolOrNull(line, "skinTestRequired") ?: boolOrNull(src, "skinTestRequired")),
			"longTempFlag" to longTempFlag,
			"orderTime" to orderTime,
			"startTime" to t("startTime"),
			"stopTime" to t("stopTime"),
			"verifyTime" to t("verifyTime"),
			"doctorId" to t("doctorId"),
			"doctorName" to t("doctorName"),
			"verifyNurseId" to t("verifyNurseId"),
			"verifyNurseName" to t("verifyNurseName"),
			"orderControl" to t("orderControl"),
			"applyNo" to t("applyNo"),
			"specimenType" to t("specimenType"),
			"bloodComponent" to t("bloodComponent"),
			"skinTestResult" to t("skinTestResult"),
			"qty" to t("qty"),
			"qtyUnit" to t("qtyUnit"),
			"remark" to t("remark"),
			"pharmReviewStatus" to t("pharmReviewStatus"),
		)
	}

	private fun labRequestMessage(src: JsonNode, action: String): Map<String, Any?> {
		val requestId = text(src, "requestId")
			?: throw IllegalArgumentException("检验申请须带 requestId")
		val status = when {
			action == "updateLabRequest" && text(src, "status")?.uppercase() in setOf("CANCEL", "CANCELLED") ->
				"CANCELLED"
			else -> text(src, "status") ?: throw IllegalArgumentException("检验申请须带 status")
		}
		val cancelled = status.equals("CANCELLED", ignoreCase = true)
		val itemName = text(src, "itemName")?.trim()?.takeIf { it.isNotEmpty() }
		val planned = text(src, "plannedExecTime")?.trim()?.takeIf { it.isNotEmpty() }
		if (!cancelled) {
			if (itemName == null) throw IllegalArgumentException("检验申请须带 itemName")
			if (planned == null) throw IllegalArgumentException("检验申请须带 plannedExecTime")
		}
		return mapOf(
			"requestId" to requestId,
			"hisOrderId" to text(src, "orderId"),
			"cureNo" to requireInpatientNo(src, "LAB_REQUEST"),
			"patientId" to text(src, "patientId"),
			"itemCode" to text(src, "itemCode"),
			"itemName" to itemName,
			"barcode" to text(src, "barcode"),
			"status" to status,
			"plannedExecTime" to planned,
			"specimenType" to text(src, "specimenType"),
		)
	}

	/** HIS 下发护理任务：taskId=厂家任务唯一号（护理幂等键），title / planTime 必带。 */
	private fun nurseTaskMessage(src: JsonNode): Map<String, Any?> {
		val taskId = text(src, "taskId")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw IllegalArgumentException("下发任务须带 taskId（厂家任务唯一号）")
		// 01-H4：title 必填，缺失直接拒收，不得兜底臆造任务标题
		val title = text(src, "title")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw IllegalArgumentException("HIS_TASK 须带 title")
		val planTime = text(src, "plannedTime")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw IllegalArgumentException("HIS_TASK 须带 plannedTime")
		return mapOf(
			"sourceRefId" to taskId,
			"cureNo" to requireInpatientNo(src, "HIS_TASK"),
			"title" to title,
			"content" to text(src, "content"),
			"planTime" to planTime,
			// 前置扫码由 adapter 定义（这里是护理自己的桥，可按厂家任务性质追加规则）；
			// 厂家报文显式给了 beforeComplete 则原样透传，护理侧做严格校验后写入任务快照
			"beforeComplete" to beforeCompleteOf(src),
			// 任务性质：厂家标了「仅告知」则落无需执行，未标走默认需执行
			"execMode" to text(src, "execMode"),
		)
	}

	/**
	 * 前置扫码配置：厂家报文 `beforeComplete` 数组原样透传；未提供返回 null（护理按系统配置 TASK.his_task 执行）。
	 * 结构化校验在护理侧 TaskExecSpec.normalize 统一做，adapter 不重复实现规则。
	 */
	private fun beforeCompleteOf(src: JsonNode): List<Map<String, Any?>>? {
		val arr = src.path("beforeComplete")
		if (!arr.isArray || arr.isEmpty) return null
		return arr.map { node ->
			mapOf(
				"op" to (text(node, "op") ?: "scan"),
				"label" to text(node, "label"),
				"expect" to text(node, "expect"),
				"scope" to text(node, "scope"),
			)
		}
	}

	/**
	 * 康复计划通知（CUSTOM 长尾）：noticeId=厂家业务唯一号→sourceRefId（规则防重键），
	 * cureNo 必填（就诊上下文）；planName/content 等全量进规则 obj.*。
	 */
	private fun rehabNoticeMessage(src: JsonNode): Map<String, Any?> {
		val noticeId = text(src, "noticeId")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw IllegalArgumentException("康复通知须带 noticeId（厂家业务唯一号）")
		val known = setOf("noticeId", "inpatientNo", "patientId", "planName", "content")
		val facts = src.fieldNames().asSequence()
			.filter { it !in known }
			.associateWith { mapper.convertValue(it.let { key -> src.get(key) }, Any::class.java) }
		return mapOf(
			"sourceRefId" to noticeId,
			"cureNo" to requireInpatientNo(src, "CUSTOM_REHAB_NOTICE"),
			"patientId" to text(src, "patientId"),
			"planName" to text(src, "planName"),
			"content" to text(src, "content"),
			"facts" to facts,
		)
	}

	private fun specimenMessage(src: JsonNode): Map<String, Any?> {
		val specimenId = text(src, "specimenId")
			?: throw IllegalArgumentException("标本须带 specimenId")
		val status = text(src, "status") ?: throw IllegalArgumentException("标本须带 status")
		val cancelled = status.equals("CANCELLED", ignoreCase = true) ||
			status.equals("CANCEL", ignoreCase = true)
		val itemName = text(src, "itemName")?.trim()?.takeIf { it.isNotEmpty() }
		val planned = text(src, "plannedExecTime")?.trim()?.takeIf { it.isNotEmpty() }
		if (!cancelled) {
			if (itemName == null) throw IllegalArgumentException("标本须带 itemName")
			if (planned == null) throw IllegalArgumentException("标本须带 plannedExecTime")
		}
		return mapOf(
			"specimenId" to specimenId,
			"requestId" to text(src, "requestId"),
			"hisOrderId" to text(src, "orderId"),
			"cureNo" to requireInpatientNo(src, "SPECIMEN_UPSERT"),
			"patientId" to text(src, "patientId"),
			"itemName" to itemName,
			"barcode" to text(src, "barcode"),
			"status" to status,
			"plannedExecTime" to planned,
		)
	}

	private fun examRequestMessage(src: JsonNode): Map<String, Any?> {
		val requestId = text(src, "requestId")
			?: throw IllegalArgumentException("检查申请须带 requestId")
		val status = text(src, "status") ?: throw IllegalArgumentException("检查申请须带 status")
		return mapOf(
			"requestId" to requestId,
			"hisOrderId" to text(src, "orderId"),
			"cureNo" to requireInpatientNo(src, "EXAM_REQUEST"),
			"patientId" to text(src, "patientId"),
			"itemCode" to text(src, "itemCode"),
			"itemName" to text(src, "itemName"),
			"status" to status,
			"plannedExecTime" to text(src, "plannedExecTime"),
		)
	}

	/**
	 * 检查申请状态变更（CU0056）：requestNo=申请单号（业务主键），eventTypeCode=HIRP012 原始码。
	 * 归一为标准5态 applyStatus，原始码 applyStatusRaw 保留供查阅；护理侧按 applyNo 更新 his_order。
	 */
	private fun examRequestStatusMessage(src: JsonNode): Map<String, Any?> {
		val requestNo = text(src, "requestNo")
			?: throw IllegalArgumentException("检查申请状态变更须带 requestNo（申请单号）")
		val raw = text(src, "eventTypeCode")
		return mapOf(
			"requestId" to requestNo,
			"hisOrderId" to text(src, "orderId"),
			"cureNo" to requireInpatientNo(src, "EXAM_REQUEST_STATUS"),
			"patientId" to text(src, "patientId"),
			"applyStatus" to NeusoftMockCanonical.examStatus(raw),
			"applyStatusRaw" to raw,
			"applyStatusName" to text(src, "eventTypeName"),
			"eventTime" to text(src, "eventTime"),
		)
	}

	/**
	 * 检验申请状态：报告状态（LI0044 / HIRP003）或标本事件（LI0038 / HIRP011）。
	 * requestNo=申请单号/医嘱号，barNo=条码号；按 action 选归一表，原始码保留。
	 */
	private fun labRequestStatusMessage(src: JsonNode, action: String): Map<String, Any?> {
		val requestNo = text(src, "requestNo")
			?: throw IllegalArgumentException("检验申请状态变更须带 requestNo（申请单号）")
		val raw = text(src, "eventTypeCode")
		val normalized = if (action == "createSpecimenEvent") {
			NeusoftMockCanonical.specimenEventStatus(raw)
		} else {
			NeusoftMockCanonical.labReportStatus(raw)
		}
		return mapOf(
			"requestId" to requestNo,
			"hisOrderId" to text(src, "orderId"),
			"cureNo" to requireInpatientNo(src, "LAB_REQUEST_STATUS"),
			"patientId" to text(src, "patientId"),
			"barcode" to text(src, "barNo"),
			"applyStatus" to normalized,
			"applyStatusRaw" to raw,
			"applyStatusName" to text(src, "eventTypeName"),
			"eventTime" to text(src, "eventTime"),
		)
	}

	private fun diagnosisMessage(src: JsonNode): Map<String, Any?> = mapOf(
		"cureNo" to requireInpatientNo(src, "DIAGNOSIS_UPSERT"),
		"patientId" to text(src, "patientId"),
		"diagnosisCode" to text(src, "diagnosisCode"),
		"diagnosis" to text(src, "diagnosis"),
		"diagnosisType" to text(src, "diagnosisType"),
	)

	private fun execPlanMessage(src: JsonNode, action: String): Map<String, Any?> {
		val cancelled = action == "cancleOrderExecuteForm"
		val plansNode = src.path("plans")
		val plans = if (plansNode.isArray && plansNode.size() > 0) {
			plansNode.map { p ->
				// 01-H4：取消动作状态由动作语义决定；其余必须显式携带 execStatus，缺失拒收不造态
				val rawStatus = text(p, "execStatus")?.trim()?.takeIf { it.isNotEmpty() }
				if (!cancelled && rawStatus == null) {
					throw IllegalArgumentException("ORDER_EXEC_PLAN plans[] 须带 execStatus（execPlanId=${text(p, "execPlanId")}）")
				}
				val planStatus = (rawStatus ?: "CANCELLED").uppercase()
				val planCancel = cancelled || planStatus in setOf("CANCEL", "CANCELLED", "VOID")
				mapOf(
					"execPlanId" to text(p, "execPlanId"),
					"hisOrderId" to (text(p, "orderId") ?: text(src, "orderId")),
					"cureNo" to (
						text(p, "inpatientNo")
							?: requireInpatientNo(src, "ORDER_EXEC_PLAN")
						),
					"execStatus" to (rawStatus ?: "CANCELLED"),
					"plannedExecTime" to (text(p, "plannedExecTime") ?: text(src, "plannedExecTime")),
					"barcode" to text(p, "barcode"),
					"itemName" to (text(p, "itemName") ?: text(src, "itemName")),
					"orderClass" to run {
						val raw = text(p, "orderClass") ?: text(src, "orderClass")
						if (planCancel && raw.isNullOrBlank()) null
						else NeusoftMockCanonical.execCareClass(
							NeusoftMockCanonical.orderClass(raw),
							!text(p, "barcode").isNullOrBlank(),
						)
					},
					"routeCode" to (text(p, "routeCode") ?: text(src, "routeCode")),
					"routeName" to (text(p, "routeName") ?: text(src, "routeName")),
					"longTempFlag" to (text(p, "longTempFlag") ?: text(src, "longTempFlag")),
					"comboId" to (text(p, "comboNo") ?: text(src, "comboNo")),
					"priorityCode" to (text(p, "priorityCode") ?: text(src, "priorityCode")),
					"skinTestRequired" to (
						boolOrNull(p, "skinTestRequired")
							?: boolOrNull(src, "skinTestRequired")
						),
					// 标本类型为属性（血/尿/痰…），透传供护理采集页提示；非类别
					"specimenType" to (text(p, "specimenType") ?: text(src, "specimenType")),
					"usageText" to (text(p, "usageText") ?: text(src, "usageText")),
					"dose" to (text(p, "dose") ?: text(src, "dose")),
					"doseUnit" to (text(p, "doseUnit") ?: text(src, "doseUnit")),
					"freqCode" to (text(p, "freqCode") ?: text(src, "freqCode")),
				)
			}
		} else {
			// 01-H4：顶层单计划形状同样必须显式携带 execStatus（取消动作除外）
			val rawStatus = text(src, "execStatus")?.trim()?.takeIf { it.isNotEmpty() }
			if (!cancelled && rawStatus == null) {
				throw IllegalArgumentException("ORDER_EXEC_PLAN 须带 execStatus（execPlanId=${text(src, "execPlanId")}）")
			}
			listOf(
				mapOf(
					"execPlanId" to text(src, "execPlanId"),
					"hisOrderId" to text(src, "orderId"),
					"cureNo" to requireInpatientNo(src, "ORDER_EXEC_PLAN"),
					"execStatus" to (rawStatus ?: "CANCELLED"),
					"plannedExecTime" to text(src, "plannedExecTime"),
					"barcode" to text(src, "barcode"),
					"itemName" to text(src, "itemName"),
					"orderClass" to NeusoftMockCanonical.execCareClass(
						NeusoftMockCanonical.orderClass(text(src, "orderClass")),
						!text(src, "barcode").isNullOrBlank(),
					),
					"routeCode" to text(src, "routeCode"),
					"routeName" to text(src, "routeName"),
					"longTempFlag" to text(src, "longTempFlag"),
					"comboId" to text(src, "comboNo"),
					"priorityCode" to text(src, "priorityCode"),
					"skinTestRequired" to boolOrNull(src, "skinTestRequired"),
					"specimenType" to text(src, "specimenType"),
					"usageText" to text(src, "usageText"),
					"dose" to text(src, "dose"),
					"doseUnit" to text(src, "doseUnit"),
					"freqCode" to text(src, "freqCode"),
				),
			)
		}
		return mapOf("plans" to plans)
	}

	/** 发血入站 → 护理现行字段（只认 productName / hisIssueId / volumeText）。 */
	private fun bloodIssueMessage(src: JsonNode): Map<String, Any?> {
		val cureNo = requireInpatientNo(src, "BLOOD_ISSUE")
		val bagNo = text(src, "bagNo")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw IllegalArgumentException("BLOOD_ISSUE 须带 bagNo")
		val productName = text(src, "productName")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw IllegalArgumentException("BLOOD_ISSUE 须带 productName")
		return mapOf(
			"cureNo" to cureNo,
			"patientId" to text(src, "patientId"),
			"wardCode" to text(src, "wardCode"),
			"bagNo" to bagNo,
			"productName" to productName,
			"productCode" to text(src, "productCode"),
			"bloodType" to text(src, "bloodType"),
			"rh" to text(src, "rh"),
			"volumeText" to text(src, "volumeText"),
			"hisIssueId" to text(src, "hisIssueId"),
			"applyNo" to text(src, "applyNo"),
			"bloodBankName" to text(src, "bloodBankName"),
		)
	}

	/** HIS 下发输血任务：只带业务键与计划输血时间，不重复发血字段。 */
	private fun bloodTaskMessage(src: JsonNode): Map<String, Any?> {
		val cureNo = requireInpatientNo(src, "BLOOD_TASK")
		val bagNo = text(src, "bagNo")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw IllegalArgumentException("BLOOD_TASK 须带 bagNo")
		return mapOf(
			"cureNo" to cureNo,
			"bagNo" to bagNo,
			"taskNo" to text(src, "taskNo"),
			"transfusionTime" to text(src, "transfusionTime"),
		)
	}

	private fun criticalMessage(src: JsonNode, action: String): Map<String, Any?> {
		val itemName = text(src, "itemName")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw IllegalArgumentException("危急值须带 itemName")
		val reportTime = text(src, "reportTime")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw IllegalArgumentException("危急值须带 reportTime")
		return mapOf(
			"criticalId" to text(src, "criticalId"),
			"cureNo" to requireInpatientNo(src, CriticalActions.RAISED),
			"patientId" to text(src, "patientId"),
			"itemName" to itemName,
			"itemCode" to text(src, "itemCode"),
			"resultValue" to text(src, "resultValue"),
			// 厂家键 unit 单映射；检查危急值（CI0063）不带单位，允许为空
			"resultUnit" to text(src, "unit"),
			"criticalLevel" to text(src, "criticalLevel"),
			"applyNo" to text(src, "applyNo"),
			"reportTime" to reportTime,
			"notifyRemark" to text(src, "notifyRemark"),
			"criticalKind" to if (action == "createExaminationCrisis") "EXAM" else "LAB",
		)
	}

	/** 危急值作废（LI0041）：criticalId=业务主键（取消幂等键），kind 按 action 分 EXAM/LAB。 */
	private fun criticalCancelMessage(src: JsonNode, action: String): Map<String, Any?> {
		val criticalId = text(src, "criticalId")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw IllegalArgumentException("危急值作废须带 criticalId")
		return mapOf(
			"criticalId" to criticalId,
			"cureNo" to requireInpatientNo(src, CriticalActions.CANCELLED),
			"patientId" to text(src, "patientId"),
			"criticalKind" to if (action == "deleteExaminationCrisis") "EXAM" else "LAB",
		)
	}

	private fun labResultMessage(src: JsonNode): Map<String, Any?> {
		val itemsNode = src.path("items")
		val items = if (itemsNode.isArray) {
			itemsNode.map { labItem(it) }
		} else {
			listOf(labItem(src))
		}
		return mapOf(
			"reportId" to text(src, "reportId"),
			"cureNo" to requireInpatientNo(src, "LAB_RESULT"),
			"patientId" to text(src, "patientId"),
			"applyNo" to text(src, "applyNo"),
			"hisOrderId" to text(src, "hisOrderId"),
			"reportTime" to text(src, "reportTime"),
			"labDoctorId" to text(src, "labDoctorId"),
			"labDoctorName" to text(src, "labDoctorName"),
			"sourceSystem" to text(src, "sourceSystem"),
			// 报告资源 URL（LI0046 sourceUrl，院内域名）：供 PC 预览报告 PDF，不存图像
			"sourceUrl" to text(src, "sourceUrl"),
			"items" to items,
		)
	}

	private fun labItem(n: JsonNode): Map<String, Any?> = mapOf(
		"itemCode" to text(n, "itemCode"),
		"itemName" to text(n, "itemName"),
		"resultValue" to text(n, "resultValue"),
		"resultUnit" to text(n, "unit"),
		"refRange" to text(n, "refRange"),
		"abnormalFlag" to text(n, "abnormalFlag"),
	)

	private fun examResultMessage(src: JsonNode): Map<String, Any?> = mapOf(
		"reportId" to text(src, "reportId"),
		"cureNo" to requireInpatientNo(src, "EXAM_RESULT"),
		"patientId" to text(src, "patientId"),
		"applyNo" to text(src, "applyNo"),
		"examCode" to text(src, "examCode"),
		"examName" to text(src, "examName"),
		"findings" to text(src, "findings"),
		"conclusion" to text(src, "conclusion"),
		"reportTime" to text(src, "reportTime"),
		"reportDoctorId" to text(src, "reportDoctorId"),
		"reportDoctorName" to text(src, "reportDoctorName"),
		"sourceSystem" to text(src, "sourceSystem"),
		// 报告图像位置（CI0064 reportImageUrl，院内域名）+ 影像唯一号：供 PC 预览影像，不存图像
		"reportImageUrl" to text(src, "reportImageUrl"),
		"imageNo" to text(src, "imageNo"),
	)

	private fun allergyMessage(src: JsonNode): Map<String, Any?> {
		val code = text(src, "allergenCode")?.trim().orEmpty()
		if (code.isEmpty()) {
			throw IllegalArgumentException("过敏入站须带 allergenCode")
		}
		val cancel = text(src, "op")?.equals("CANCEL", ignoreCase = true) == true
			|| src.path("active").takeIf { !it.isMissingNode && !it.isNull }?.asBoolean(true) == false
		return mapOf(
			"patientId" to text(src, "patientId"),
			"cureNo" to requireInpatientNo(src, "PATIENT_ALLERGY_UPDATE"),
			"medicalRecordNo" to text(src, "medicalRecordNo"),
			"op" to if (cancel) "CANCEL" else "UPSERT",
			"allergies" to listOf(
				mapOf(
					"allergenCode" to code,
					"allergenName" to (text(src, "allergenName") ?: code),
					"reaction" to text(src, "reaction"),
					"allergyType" to text(src, "allergyType"),
					"severityCode" to text(src, "severityCode"),
					"severityName" to text(src, "severityName"),
					"recordedTime" to text(src, "recordedTime"),
					"active" to !cancel,
				),
			),
			"replaceAll" to false,
		)
	}

	private fun isolationMessage(src: JsonNode): Map<String, Any?> {
		val flagNode = src.path("isolationFlag")
		// 01-H4：缺隔离标志直接拒收，不得臆造「隔离」临床业务值
		val flag = when {
			flagNode.isMissingNode || flagNode.isNull ->
				throw IllegalArgumentException("PATIENT_ISOLATION_UPDATE 须带 isolationFlag")
			flagNode.isBoolean -> flagNode.asBoolean()
			else -> flagNode.asText().trim().lowercase().let { raw ->
				when (raw) {
					"true", "1", "y", "yes" -> true
					"false", "0", "n", "no" -> false
					else -> throw IllegalArgumentException("isolationFlag 取值非法：$raw")
				}
			}
		}
		return mapOf(
			"cureNo" to requireInpatientNo(src, "PATIENT_ISOLATION_UPDATE"),
			"patientId" to text(src, "patientId"),
			"isolationFlag" to flag,
			"isolationCode" to text(src, "isolationCode"),
			"isolationName" to text(src, "isolationName"),
		)
	}

	private fun surgeryMessage(src: JsonNode, action: String): Map<String, Any?> {
		// 取消动作按 action 派生 CANCELLED（同 admitCancelMessage 先例）；其余动作 status 必填，缺失拒收
		val raw = if (action == "cancleOperationPlan") "CANCELLED"
			else text(src, "status") ?: throw IllegalArgumentException("手术计划须带 status")
		return mapOf(
			"surgeryId" to text(src, "surgeryId"),
			"cureNo" to requireInpatientNo(src, "SURGERY_UPSERT"),
			"patientId" to text(src, "patientId"),
			"hisVisitId" to text(src, "visitId"),
			"surgeryName" to text(src, "surgeryName"),
			"scheduledTime" to text(src, "scheduledTime"),
			"orName" to text(src, "orName"),
			"surgeonName" to text(src, "surgeonName"),
			"preOpPrep" to text(src, "preOpPrep"),
			// 厂家别名在此归一为护理契约标准码
			"status" to canonicalizeSurgeryStatus(raw),
			"statusReason" to text(src, "statusReason"),
		)
	}

	/** 厂家手术状态 → 护理标准码：SCHEDULED / IN_PROGRESS / COMPLETED / CANCELLED。 */
	private fun canonicalizeSurgeryStatus(raw: String): String = when (raw.trim().uppercase()) {
		"CANCELLED", "CANCEL", "CANCELED" -> "CANCELLED"
		"COMPLETED", "FINISHED", "DONE" -> "COMPLETED"
		"IN_PROGRESS", "STARTED", "OPERATING", "IN_OPERATION" -> "IN_PROGRESS"
		"SCHEDULED" -> "SCHEDULED"
		else -> throw IllegalArgumentException("未识别的手术状态：$raw（adapter 须归一为标准码）")
	}

	private fun dictSyncEvents(
		eventId: String,
		hospital: String?,
		action: String,
		src: JsonNode,
	): List<IntegrationMessage<IntegrationPayload>> {
		val deptItems = ArrayList<Map<String, Any?>>()
		val wardItems = ArrayList<Map<String, Any?>>()
		val itemsNode = src.path("items")
		if (itemsNode.isArray && itemsNode.size() > 0) {
			itemsNode.forEach { item ->
				val kind = text(item, "dictType")?.uppercase()
					?: throw IllegalArgumentException("字典项缺少 dictType")
				if (kind == "WARD") {
					val code = text(item, "wardCode") ?: return@forEach
					wardItems.add(
						mapOf(
							"code" to code,
							"name" to (text(item, "wardName") ?: code),
							"parentCode" to text(item, "deptCode"),
							"enabled" to (boolOrNull(item, "enabled") ?: statusEnabled(item)),
							"sortNo" to intOrNull(item, "sortNo"),
							"syncMode" to text(item, "syncMode"),
						),
					)
				} else {
					val code = text(item, "deptCode") ?: return@forEach
					deptItems.add(
						mapOf(
							"code" to code,
							"name" to (text(item, "deptName") ?: code),
							"enabled" to (boolOrNull(item, "enabled") ?: statusEnabled(item)),
							"sortNo" to intOrNull(item, "sortNo"),
							"syncMode" to text(item, "syncMode"),
						),
					)
				}
			}
		} else {
			throw IllegalArgumentException("DICT_SYNC 须带 items[].dictType，禁止由 wardCode/deptCode 推断")
		}
		val out = ArrayList<IntegrationMessage<IntegrationPayload>>()
		if (deptItems.isNotEmpty()) {
			out.add(
				event(
					"$eventId-DEPT",
					OrgActions.DICT_SNAPSHOT_SYNCED,
					hospital,
					action,
					mapOf(
						"dictType" to "DEPT",
						"syncMode" to text(src, "syncMode"),
						"items" to deptItems,
					),
				),
			)
		}
		if (wardItems.isNotEmpty()) {
			out.add(
				event(
					"$eventId-WARD",
					OrgActions.DICT_SNAPSHOT_SYNCED,
					hospital,
					action,
					mapOf(
						"dictType" to "WARD",
						"syncMode" to text(src, "syncMode"),
						"items" to wardItems,
					),
				),
			)
		}
		if (out.isEmpty()) {
			throw IllegalArgumentException("科室/病区报文缺少 code")
		}
		return out
	}

	private fun employeeEvents(
		eventId: String,
		hospital: String?,
		action: String,
		src: JsonNode,
	): List<IntegrationMessage<IntegrationPayload>> {
		val itemsNode = src.path("items")
		val items = if (itemsNode.isArray && itemsNode.size() > 0) itemsNode.toList() else listOf(src)
		val standardAction = if (action == "createPractitioner") OrgActions.STAFF_REGISTERED else OrgActions.STAFF_UPDATED
		return items.mapIndexed { index, item ->
			val message = mapEmployeeItem(item, if (itemsNode.isArray) "EMPLOYEE_SYNC.items" else "EMPLOYEE_SYNC")
			val staffId = message["staffId"]?.toString().orEmpty()
			val id = if (items.size == 1) eventId else "$eventId:$staffId:$index"
			event(id, standardAction, hospital, action, message)
		}
	}

	private fun mapEmployeeItem(n: JsonNode, context: String): Map<String, Any?> {
		val empNo = text(n, "emplCode")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw IllegalArgumentException("$context 须带 emplCode")
		return mapOf(
			"staffId" to empNo,
			"staffName" to (text(n, "emplName") ?: empNo),
			"deptCode" to text(n, "deptCode"),
			"wardCode" to text(n, "wardCode"),
			"staffType" to (text(n, "staffType") ?: throw IllegalArgumentException("$context 须带 staffType")),
			"phone" to text(n, "phone"),
			"titleName" to text(n, "titleName"),
			"enabled" to (boolOrNull(n, "enabled") ?: statusEnabled(n)),
			"sortNo" to intOrNull(n, "sortNo"),
			"syncMode" to text(n, "syncMode"),
		)
	}

	private fun statusEnabled(n: JsonNode): Boolean =
		!text(n, "status").equals("N", ignoreCase = true) &&
			!text(n, "status").equals("DISABLED", ignoreCase = true)

	private fun MutableMap<String, Any?>.putIfNotBlank(key: String, value: String?) {
		val v = value?.trim().orEmpty()
		if (v.isNotEmpty()) this[key] = v
	}

	/** 厂家键 inpatientNo → 护理 cureNo（只认 inpatientNo）。 */
	private fun requireInpatientNo(src: JsonNode, context: String = "报文"): String =
		text(src, "inpatientNo")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw IllegalArgumentException("$context 须带 inpatientNo")

	private fun text(n: JsonNode, field: String): String? {
		val v = n.path(field)
		if (v.isMissingNode || v.isNull) return null
		val s = if (v.isValueNode) v.asText() else v.toString()
		return s.trim().ifBlank { null }
	}

	private fun intOrNull(n: JsonNode, field: String): Int? {
		val v = n.path(field)
		if (v.isMissingNode || v.isNull) return null
		if (v.isNumber) return v.asInt()
		return v.asText().trim().toIntOrNull()
	}

	private fun boolOrNull(n: JsonNode, field: String): Boolean? {
		val v = n.path(field)
		if (v.isMissingNode || v.isNull) return null
		return when {
			v.isBoolean -> v.booleanValue()
			v.isNumber -> v.asInt() != 0
			else -> v.asText().trim().lowercase() in setOf("1", "true", "y", "yes")
		}
	}
}
