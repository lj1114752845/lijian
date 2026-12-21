package com.ljq.nursing.modules.orderexec.application.outbound

import com.ljq.his.api.Direction
import com.ljq.his.api.integration.Actor
import com.ljq.his.api.integration.AggregateRef
import com.ljq.his.api.integration.BloodEventReportData
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.MessageKind
import com.ljq.his.api.integration.SubjectRef
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.his.application.outbound.HisOutboundGateway
import com.ljq.nursing.modules.his.domain.HisOutboundPushResult
import com.ljq.nursing.modules.orderexec.application.HisVisitLocate
import com.ljq.nursing.modules.orderexec.application.OrderExecVisitSupport
import com.ljq.nursing.modules.transfusion.application.BloodEventCodes
import org.springframework.stereotype.Component
import java.time.Instant

/** 输血执行事件出站：BLOOD category + 护理步骤 action，厂家编码由 adapter 映射。 */
@Component
class BloodEventOutbound(
	private val outbound: HisOutboundGateway,
	private val visits: OrderExecVisitSupport,
) {
	fun push(
		transfusionId: String,
		bagId: String,
		cureNo: String,
		patientId: String,
		bagNo: String?,
		requestNo: String?,
		donationCode: String?,
		issueNo: String?,
		outStoreNo: String?,
		action: String,
		actionName: String,
		eventAt: Instant,
		actor: AuditActor,
		otherEmpNo: String? = null,
		otherName: String? = null,
		payload: Map<String, Any?> = emptyMap(),
		remark: String? = null,
	): HisOutboundPushResult {
		val normalizedBagId = bagId.trim()
		if (normalizedBagId.isEmpty()) throw BizException.badRequest("输血回写缺少血袋 ID")
		val normalizedAction = action.trim().uppercase()
		val requestId = BloodEventCodes.bagSubjectKey(normalizedBagId, normalizedAction)
		val visit = visits.visitLocate(cureNo)
		val message = IntegrationMessage(
			messageId = requestId,
			direction = Direction.OUT,
			messageKind = MessageKind.EVENT,
			category = IntegrationCategories.BLOOD,
			action = normalizedAction,
			occurredAt = eventAt,
			aggregate = AggregateRef("BLOOD_BAG", normalizedBagId),
			subject = subject(patientId, cureNo, visit),
			data = BloodEventReportData(
				transfusionId = transfusionId,
				bagId = normalizedBagId,
				bagNo = bagNo,
				actionName = actionName,
				eventAt = eventAt,
				operator = Actor(actor.empNo, actor.name),
				remark = remark,
				requestNo = requestNo,
				donationCode = donationCode,
				issueNo = issueNo,
				outStoreNo = outStoreNo,
				otherOperator = if (otherEmpNo.isNullOrBlank()) null else Actor(otherEmpNo, otherName.orEmpty()),
				details = payload,
			),
		)
		return outbound.push(message)
	}

	private fun subject(patientId: String, cureNo: String, visit: HisVisitLocate?): SubjectRef = SubjectRef(
		patientId = patientId,
		visitId = visit?.visitId,
		visitNo = cureNo,
		visitSqNo = visit?.visitSqNo,
		visitTypeCode = visit?.visitTypeCode,
		visitTypeName = visit?.visitTypeName,
		wardCode = visit?.wardCode,
		wardName = visit?.wardName,
		deptCode = visit?.deptCode,
		deptName = visit?.deptName,
		bedNo = visit?.bedNo,
	)
}
