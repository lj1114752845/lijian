package com.ljq.nursing.journey

import com.ljq.his.api.Direction
import com.ljq.his.api.integration.AggregateRef
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.IntegrationPayload
import com.ljq.his.api.integration.InboundStatus
import com.ljq.his.api.integration.MessageKind
import com.ljq.his.api.integration.PatientSnapshot
import com.ljq.his.api.integration.VisitEventData
import com.ljq.his.api.integration.VisitSnapshot
import com.ljq.nursing.modules.his.application.HisInboundService
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.UUID

/** 旅程测共用：超管身份、入站投递、样例报文。 */
object JourneySupport {
	private val zone = ZoneId.of("Asia/Shanghai")

	fun admin(): LoginUser =
		LoginUser(
			id = 1,
			empNo = "Admin",
			name = "超管",
			reserved = true,
			roles = listOf("ADMIN"),
			permissions = emptyList(),
			dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
			defaultDeptId = null,
			defaultDeptName = null,
		)

	fun nowIso(): String = OffsetDateTime.now(zone).toString()

	fun uid(prefix: String): String = "$prefix${UUID.randomUUID().toString().replace("-", "").take(12)}"

	fun message(
		category: String,
		action: String,
		data: IntegrationPayload,
		messageId: String = uid("J_${action}_"),
	): IntegrationMessage<IntegrationPayload> =
		IntegrationMessage(
			messageId = messageId,
			direction = Direction.IN,
			messageKind = MessageKind.EVENT,
			category = category,
			action = action,
			occurredAt = Instant.now(),
			aggregate = AggregateRef(type = category, id = messageId),
			data = data,
		)

	fun push(
		inbound: HisInboundService,
		action: String,
		data: IntegrationPayload,
		category: String = IntegrationCategories.VISIT,
	) {
		val result = inbound.dispatch(
			message(category = category, action = action, data = data),
			requestId = uid("req_"),
		)
		check(result.status == InboundStatus.APPLIED) {
			"入站未 APPLIED category=$category action=$action status=${result.status} error=${result.error?.message}"
		}
	}

	fun admitBody(
		patientId: String,
		cureNo: String,
		wardCode: String,
		wardName: String,
		bedNo: String,
		deptCode: String? = null,
		deptName: String? = null,
	): VisitEventData {
		val admitTime = OffsetDateTime.now(zone).toInstant()
		return VisitEventData(
			visitNo = cureNo,
			patientId = patientId,
			visitId = "HV$cureNo",
			status = "IN",
			wardCode = wardCode,
			wardName = wardName,
			deptCode = deptCode ?: wardCode,
			deptName = deptName ?: wardName,
			bedNo = bedNo,
			admitTime = admitTime,
			nurseLevel = "II",
			diagnosis = "旅程测试诊断",
			patient = PatientSnapshot(
				patientId = patientId,
				name = "旅程测患者",
				medicalRecordNo = "MR$cureNo",
				genderName = "女",
				genderCode = "2",
				ageText = "45岁",
			),
			visit = VisitSnapshot(
				visitId = "HV$cureNo",
				visitNo = cureNo,
				patientId = patientId,
				status = "IN",
				wardCode = wardCode,
				wardName = wardName,
				deptCode = deptCode ?: wardCode,
				deptName = deptName ?: wardName,
				bedNo = bedNo,
				admitTime = admitTime,
				nurseLevel = "II",
				diagnosis = "旅程测试诊断",
			),
		)
	}

	fun drugOrderBody(hisOrderId: String, cureNo: String, patientId: String): Map<String, Any?> =
		mapOf(
			"hisOrderId" to hisOrderId,
			"cureNo" to cureNo,
			"patientId" to patientId,
			"orderClass" to "DRUG",
			"orderStatus" to "VERIFIED",
			"itemCode" to "DRUG_J1",
			"itemName" to "氯化钠注射液",
			"dose" to "100",
			"doseUnit" to "ml",
			"freqCode" to "qd",
			"freqName" to "每日一次",
			"routeCode" to "IV",
			"routeName" to "静脉滴注",
			"startTime" to nowIso(),
			"skinTestRequired" to false,
		)

	fun execPlanBody(
		execPlanId: String,
		hisOrderId: String,
		cureNo: String,
		barcode: String,
		wardCode: String,
		execStatus: String = "PENDING",
		execType: String = "DIRECT",
		itemName: String = "氯化钠注射液",
		orderClass: String = "DRUG",
	): Map<String, Any?> =
		mapOf(
			"execType" to execType,
			"plans" to listOf(
				mapOf(
					"execPlanId" to execPlanId,
					"hisOrderId" to hisOrderId,
					"cureNo" to cureNo,
					"plannedExecTime" to nowIso(),
					"execStatus" to execStatus,
					"barcode" to barcode,
					"wardCode" to wardCode,
					"execType" to execType,
					"itemName" to itemName,
					"orderClass" to orderClass,
					"routeName" to "静脉滴注",
					"dose" to "100",
					"doseUnit" to "ml",
					"freqCode" to "qd",
					"skinTestRequired" to false,
				),
			),
		)
}
