package com.ljq.nursing.modules.orderexec.application.outbound

import com.ljq.his.api.Direction
import com.ljq.his.api.integration.Actor
import com.ljq.his.api.integration.AggregateRef
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.MessageKind
import com.ljq.his.api.integration.SkinActions
import com.ljq.his.api.integration.SkinTestResultData
import com.ljq.his.api.integration.SubjectRef
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.his.application.outbound.HisOutboundGateway
import com.ljq.nursing.modules.his.domain.HisOutboundPushResult
import com.ljq.nursing.modules.his.domain.HisOutboundResultCarrier
import com.ljq.nursing.modules.his.domain.HisOutboundStatus
import com.ljq.nursing.modules.orderexec.application.HisVisitLocate
import com.ljq.nursing.modules.orderexec.application.OrderExecVisitSupport
import com.ljq.nursing.modules.orderexec.application.SkinTestOutcome
import com.ljq.nursing.modules.orderexec.infra.HisOrderJdbcRepository
import org.springframework.stereotype.Component

data class SkinTestPushResult(
	val outcome: SkinTestOutcome.Parsed,
	override val outboundResult: HisOutboundPushResult,
) : HisOutboundResultCarrier

/** 皮试结果出站（SKIN category + 步骤 action）与本地医嘱镜像。 */
@Component
class SkinTestOutbound(
	private val orders: HisOrderJdbcRepository,
	private val outbound: HisOutboundGateway,
	private val visits: OrderExecVisitSupport,
) {
	/** 床旁皮试：直接消费文书步骤已经抽好的结果。 */
	fun pushForBedside(
		work: BedsideWorkRow,
		actor: AuditActor,
		extracted: Map<String, String?>?,
		recordId: String?,
		action: String = SkinActions.RESULT,
	): SkinTestPushResult =
		pushInternal(
			id = work.id,
			cureNo = work.cureNo,
			patientId = work.patientId,
			sourceRefId = work.sourceRefId,
			payloadRaw = work.payload,
			actor = actor,
			extracted = extracted,
			recordId = recordId,
			action = action,
		)

	/** 皮试出站成功后写本地医嘱皮试结果列（短事务内调用）。 */
	fun applyMirror(outcome: SkinTestOutcome.Parsed, actor: AuditActor) {
		outcome.hisOrderId?.trim()?.takeIf { it.isNotEmpty() }?.let { oid ->
			orders.markSkinTestResult(oid, outcome.resultCode, actor)
		}
	}

	private fun pushInternal(
		id: String,
		cureNo: String,
		patientId: String,
		sourceRefId: String?,
		payloadRaw: String?,
		actor: AuditActor,
		extracted: Map<String, String?>?,
		recordId: String?,
		action: String,
	): SkinTestPushResult {
		val payload = visits.parsePayload(payloadRaw)
		val outcome = SkinTestOutcome.parse(extracted, payload)
		val visit = visits.visitLocate(cureNo)
		val execPlanId = outcome.execPlanId
			?: sourceRefId?.trim()?.ifBlank { null }
		val normalizedAction = action.trim().uppercase()
		val requestId = "ST-$execPlanId-${outcome.hisOrderId ?: id}-$normalizedAction"
		val message = IntegrationMessage(
			messageId = requestId,
			direction = Direction.OUT,
			messageKind = MessageKind.EVENT,
			category = IntegrationCategories.SKIN,
			action = normalizedAction,
			occurredAt = actor.at,
			aggregate = AggregateRef("EXEC_PLAN", execPlanId ?: outcome.hisOrderId ?: id),
			subject = subject(patientId, cureNo, visit),
			data = SkinTestResultData(
				execPlanId = execPlanId,
				orderId = outcome.hisOrderId,
				actionName = outcome.resultName,
				result = outcome.resultCode,
				recordId = recordId?.trim()?.ifBlank { null },
				recorder = Actor(actor.empNo, actor.name),
				recordedAt = actor.at,
				testTime = outcome.testTime,
				readTime = outcome.readTime,
				site = outcome.site,
				siteName = outcome.siteName,
				observeMin = outcome.observeMin,
				reaction = outcome.reaction,
				remark = outcome.remark,
				method = outcome.method,
				drugName = outcome.drugName,
			),
		)
		val pushed = outbound.push(message)
		HisOutboundStatus.requireAck(pushed, "皮试结果提交失败")
		return SkinTestPushResult(outcome, pushed)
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
