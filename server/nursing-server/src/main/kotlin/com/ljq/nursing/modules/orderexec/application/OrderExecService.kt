package com.ljq.nursing.modules.orderexec.application

import com.ljq.nursing.modules.orderexec.application.outbound.SkinTestOutbound
import com.ljq.nursing.modules.orderexec.application.outbound.SkinTestPushResult
import com.ljq.nursing.modules.orderexec.application.outbound.BloodEventOutbound

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.his.api.Direction
import com.ljq.his.api.integration.Actor
import com.ljq.his.api.integration.AggregateRef
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.MessageKind
import com.ljq.his.api.integration.OrderActions
import com.ljq.his.api.integration.OrderReviewSubmitData
import com.ljq.his.api.integration.ReviewResult
import com.ljq.his.api.integration.SubjectRef
import com.ljq.his.api.integration.ExecutionReportData
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bed.application.WardDataScope
import com.ljq.nursing.modules.his.application.outbound.HisOutboundGateway
import com.ljq.nursing.modules.his.domain.HisOutboundPushResult
import com.ljq.nursing.modules.his.domain.HisOutboundStatus
import com.ljq.nursing.modules.bedside.application.BedsideSourceTypes
import com.ljq.nursing.modules.bedside.application.BedsideWorkKinds
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.orderexec.domain.HisOrderStatuses
import com.ljq.nursing.modules.orderexec.domain.OrderReviewStatuses
import com.ljq.nursing.modules.orderexec.domain.VisitAttrOrderClasses
import com.ljq.nursing.modules.orderexec.api.dto.HisOrderVo
import com.ljq.nursing.modules.orderexec.api.dto.ReviewOrderRequest
import com.ljq.nursing.modules.orderexec.api.dto.ReviewOrderResultVo
import com.ljq.nursing.modules.his.application.HisTaskPayloadKeys
import com.ljq.nursing.modules.orderexec.infra.HisOrderJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant

/**
 * 医嘱查询、护理审嘱（ORDER_REVIEW）、执行回写（ORDER_EXEC）门面。
 * 皮试 / 输血出站分别见 [SkinTestOutbound]、[BloodEventOutbound]。
 * 出站 HTTP 不在长事务内：先 push ACK，再短事务写本地终态。
 */
@Service
class OrderExecService(
	private val orders: HisOrderJdbcRepository,
	private val wardScope: WardDataScope,
	private val outbound: HisOutboundGateway,
	private val objectMapper: ObjectMapper,
	private val visits: OrderExecVisitSupport,
	private val skinOutbound: SkinTestOutbound,
	private val bloodOutbound: BloodEventOutbound,
	transactionManager: PlatformTransactionManager,
) {
	private val tx = TransactionTemplate(transactionManager)

	fun listOrders(user: LoginUser, cureNo: String): List<HisOrderVo> {
		val cure = cureNo.trim()
		assertVisitInScope(user, cure)
		val rows = orders.findByCureNo(cure)
			.filter { !VisitAttrOrderClasses.isVisitAttr(it.orderClass) }
		return sortForOrderSheet(rows).map { it.toVo() }
	}

	/** 医嘱、结果与代次共同组成幂等键；重开审核会进入新代次。 */
	private fun reviewRequestId(target: HisOrderJdbcRepository.OrderRow, result: String): String {
		val gen = target.reviewOutboundRequestId?.substringAfterLast("-g", "")?.toIntOrNull() ?: 0
		return "OR-${target.hisOrderId}-$result-g${gen + 1}"
	}

	/** 成组逐条取得 HIS ACK 后才在短事务内落审；失败不保留审核。 */
	fun reviewOrder(user: LoginUser, hisOrderId: String, req: ReviewOrderRequest): ReviewOrderResultVo {
		val id = hisOrderId.trim()
		if (id.isEmpty()) throw BizException.badRequest("医嘱号不能为空")
		val result = OrderReviewStatuses.normalize(req.result)
			?: throw BizException.badRequest("审核结果须为 APPROVED 或 REJECTED")
		val remark = req.remark?.trim()?.ifBlank { null }
		if (result == OrderReviewStatuses.REJECTED && remark.isNullOrBlank()) {
			throw BizException.badRequest("退回须填写原因")
		}

		val row = orders.findById(id) ?: throw BizException.badRequest("医嘱不存在")
		if (VisitAttrOrderClasses.isVisitAttr(row.orderClass)) {
			throw BizException.badRequest("属性类医嘱无需审核")
		}
		assertVisitInScope(user, row.cureNo)
		val comboId = row.comboId?.trim()?.ifBlank { null }
		val mates = if (comboId == null) listOf(row) else orders.findByCureNoAndComboId(row.cureNo, comboId)
		if (mates.isEmpty()) {
			throw BizException.badRequest("医嘱不存在")
		}
		if (mates.any { HisOrderStatuses.blocksNurseReview(it.orderStatus) }) {
			if (comboId != null) {
				throw BizException.conflict("成组医嘱含停止或作废，不能审核")
			}
			throwStaleOrder(mates.first { HisOrderStatuses.blocksNurseReview(it.orderStatus) })
		}
		if (mates.any { it.reviewStatus != OrderReviewStatuses.PENDING }) {
			if (comboId != null && mates.size > 1) {
				throw BizException.conflict("成组医嘱须整组审核，组内状态不一致")
			}
			throwStaleOrder(mates.first { it.reviewStatus != OrderReviewStatuses.PENDING })
		}

		val actor = AuditActor.of(user)
		val visit = visitLocate(row.cureNo)
		var lastStatus = ""
		var lastError: String? = null
		var lastRequestId = "OR-$id-$result"
		val pushed = mutableListOf<HisOutboundPushResult>()
		for ((index, target) in mates.withIndex()) {
			val requestId = reviewRequestId(target, result)
			val push = outbound.push(reviewIntegrationMessage(target, visit, result, remark, actor, requestId))
			pushed += push
			val prefix = if (mates.size > 1) {
				"医嘱审核提交失败，审核未生效（组内第 ${index + 1} 条）"
			} else {
				"医嘱审核提交失败，审核未生效"
			}
			HisOutboundStatus.requireAck(push, prefix)
			lastStatus = push.status
			lastError = push.errorMsg
			lastRequestId = requestId
		}
		tx.executeWithoutResult {
			for (target in mates) {
				val requestId = reviewRequestId(target, result)
				val n = orders.markReviewed(target.hisOrderId, result, remark, requestId, actor)
				if (n == 0) {
					val latest = orders.findById(target.hisOrderId) ?: throw BizException.badRequest("医嘱不存在")
					throwStaleOrder(latest)
				}
			}
		}
		pushed.forEach { it.publishAfterCommit() }

		return ReviewOrderResultVo(
			hisOrderId = id,
			comboId = comboId,
			hisOrderIds = mates.map { it.hisOrderId },
			reviewStatus = result,
			outboundStatus = lastStatus,
			outboundRequestId = lastRequestId,
			outboundError = lastError,
		)
	}

	/**
	 * 床旁步骤出站：category 使用七类床旁业务域，action 直接使用护理步骤码，
	 * 厂家 action 映射只发生在 adapter。成组输液按 comboMembers 逐条回写；
	 * [execTimes] 1=首次确认、2=第二次确认（结束）。
	 *
	 * 任务完成本身不回写 HIS：`his_care` 已退役，医嘱执行回写只走本方法；
	 * 危急值为通知型，签收留痕只在 lmn_critical_value，不产生出站。
	 * CRITICAL_ACK / EXAM_CRITICAL_ACK 出站已移除。
	 */
	fun pushBedsideStep(
		work: BedsideWorkRow,
		action: String,
		actionName: String,
		execTimes: Int,
		actor: AuditActor,
		details: Map<String, Any?> = emptyMap(),
	): HisOutboundPushResult? {
		if (!isBedsideHisExecWriteback(work)) return null
		val members = parseComboMembers(work.payload)
		if (members.isEmpty()) {
			// 成组作业缺成员时禁止把 COMBO:… 当 execPlanId 出站
			if (work.sourceRefId.trim().startsWith("COMBO:", ignoreCase = true)) {
				throw BizException.conflict("成组输液缺少 comboMembers，无法回写 HIS")
			}
			return pushOrderExec(
				cureNo = work.cureNo,
				patientId = work.patientId,
				sourceRefId = work.sourceRefId,
				payload = work.payload,
				actor = actor,
				execTimes = execTimes,
				action = action,
				actionName = actionName,
				category = work.category,
				requestId = "BE-WORK:${work.id}:${action.trim().uppercase()}",
				details = details,
			)
		}
		// 成组回写逐个成员独立提交；全部 ACK 后才返回，任一项失败都阻断本步骤。
		val failures = mutableListOf<String>()
		var lastResult: HisOutboundPushResult? = null
		for ((index, m) in members.withIndex()) {
			val planId = m[HisTaskPayloadKeys.EXEC_PLAN_ID]?.toString()?.trim()?.ifBlank { null }
			if (planId == null) {
				val label = m[HisTaskPayloadKeys.ITEM_NAME]?.toString()?.trim()?.ifBlank { null }
					?: m[HisTaskPayloadKeys.HIS_ORDER_ID]?.toString()?.trim()?.ifBlank { null }
				failures += "第${index + 1}项${label?.let { "（$it）" }.orEmpty()}缺少 execPlanId，未回写"
				continue
			}
			val patched = patchPayloadForMember(work.payload, m)
			try {
				lastResult = pushOrderExec(
					cureNo = work.cureNo,
					patientId = work.patientId,
					sourceRefId = planId,
					payload = patched,
					actor = actor,
					execTimes = execTimes,
					action = action,
					actionName = actionName,
					category = work.category,
					requestId = "BE-WORK:${work.id}:${action.trim().uppercase()}:$planId",
					details = details,
				)
			} catch (e: Exception) {
				failures += "$planId（${e.message ?: e.javaClass.simpleName}）"
			}
		}
		if (failures.isNotEmpty()) {
			throw BizException.conflict(
				"成组回写 ${members.size} 项中 ${failures.size} 项失败，请重新提交原步骤：${failures.joinToString("；")}",
			)
		}
		return lastResult
	}

	/** 输血血袋步骤出站（category=BLOOD，action 为可配置步骤码）。 */
	fun pushBloodEvent(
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
	): HisOutboundPushResult =
		bloodOutbound.push(
			transfusionId = transfusionId,
			bagId = bagId,
			cureNo = cureNo,
			patientId = patientId,
			bagNo = bagNo,
			requestNo = requestNo,
			donationCode = donationCode,
			issueNo = issueNo,
			outStoreNo = outStoreNo,
			action = action,
			actionName = actionName,
			eventAt = eventAt,
			actor = actor,
			otherEmpNo = otherEmpNo,
			otherName = otherName,
			payload = payload,
			remark = remark,
		)

	private fun isBedsideHisExecWriteback(work: BedsideWorkRow): Boolean =
		work.sourceType.equals(BedsideSourceTypes.HIS_EXEC, ignoreCase = true)

	/** 床旁皮试结果出站，使用文书步骤已经抽好的结果。 */
	fun pushSkinTestResultForBedside(
		work: BedsideWorkRow,
		actor: AuditActor,
		extracted: Map<String, String?>?,
		recordId: String?,
		action: String,
	): SkinTestPushResult =
		skinOutbound.pushForBedside(work, actor, extracted, recordId, action)

	/** 皮试出站成功后写本地医嘱皮试结果列（短事务内调用）。 */
	fun applySkinTestMirror(outcome: SkinTestOutcome.Parsed, actor: AuditActor) =
		skinOutbound.applyMirror(outcome, actor)

	/**
	 * 普通执行计划回写：HIS 未明确 ACK 时抛出，调用方不得推进或完成护理业务。
	 * [execTimes]：1=第一次确认（口服/注射完成，或输液开始）；2=第二次确认（输液结束）。
	 */
	private fun pushOrderExec(
		cureNo: String,
		patientId: String,
		sourceRefId: String?,
		payload: String?,
		actor: AuditActor,
		execTimes: Int,
		action: String,
		actionName: String,
		remark: String? = null,
		category: String,
		requestId: String,
		details: Map<String, Any?>,
	): HisOutboundPushResult {
		val payloadMap = parsePayload(payload)
		val execPlanId = payloadMap[HisTaskPayloadKeys.EXEC_PLAN_ID]?.toString()?.trim()?.ifBlank { null }
			?: sourceRefId?.trim()?.ifBlank { null }
			?: throw BizException.badRequest("执行任务缺少 execPlanId")
		val hisOrderId = payloadMap[HisTaskPayloadKeys.HIS_ORDER_ID]?.toString()?.trim()?.ifBlank { null }
		val message = executionIntegrationMessage(
			cureNo = cureNo,
			patientId = patientId,
			execPlanId = execPlanId,
			hisOrderId = hisOrderId,
			actor = actor,
			execTimes = execTimes,
			action = action,
			actionName = actionName,
			remark = remark,
			category = category,
			requestId = requestId,
			details = details,
		)
		val push = outbound.push(message)
		HisOutboundStatus.requireAck(push, "执行提交失败")
		return push
	}

	private fun executionIntegrationMessage(
		cureNo: String,
		patientId: String,
		execPlanId: String,
		hisOrderId: String?,
		actor: AuditActor,
		execTimes: Int,
		action: String,
		actionName: String,
		remark: String?,
		category: String,
		requestId: String,
		details: Map<String, Any?>,
	): IntegrationMessage<ExecutionReportData> {
		val normalizedCategory = BedsideWorkKinds.normalize(category)
			?: throw BizException.badRequest("未知床旁业务类别：$category")
		val normalizedAction = action.trim().uppercase()
		if (normalizedAction.isEmpty()) throw BizException.badRequest("床旁步骤缺少 action")
		return IntegrationMessage(
			messageId = requestId,
			direction = Direction.OUT,
			messageKind = MessageKind.EVENT,
			category = normalizedCategory,
			action = normalizedAction,
			occurredAt = actor.at,
			aggregate = AggregateRef("EXEC_PLAN", execPlanId, execTimes.toLong()),
			subject = subjectOf(cureNo, patientId, visitLocate(cureNo)),
			data = ExecutionReportData(
				execPlanId = execPlanId,
				orderId = hisOrderId.orEmpty(),
				actionName = actionName,
				execTimes = execTimes,
				executor = Actor(actor.empNo, actor.name),
				occurredAt = actor.at,
				remark = remark,
				details = details,
			),
		)
	}

	private fun subjectOf(cureNo: String, patientId: String, visit: HisVisitLocate?): SubjectRef = SubjectRef(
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

	private fun parsePayload(raw: String?): Map<String, Any?> = visits.parsePayload(raw)

	private fun HisOrderJdbcRepository.OrderRow.toVo() = HisOrderVo(
		hisOrderId = hisOrderId,
		comboId = comboId,
		comboSeq = comboSeq,
		recipeId = recipeId,
		recipeSeq = recipeSeq,
		cureNo = cureNo,
		orderClass = orderClass,
		orderStatus = orderStatus,
		itemCode = itemCode,
		itemName = itemName,
		dose = dose,
		doseUnit = doseUnit,
		freqCode = freqCode,
		freqName = freqName,
		routeCode = routeCode,
		routeName = routeName,
		startTime = startTime,
		longTempFlag = longTempFlag,
		orderTime = orderTime,
		skinTestRequired = skinTestRequired,
		skinTestResult = skinTestResult,
		reviewStatus = reviewStatus,
		reviewTime = reviewTime,
		reviewerId = reviewerId,
		reviewerName = reviewerName,
		reviewRemark = reviewRemark,
		reviewChanged = reviewChanged,
		reviewPriorItem = reviewPriorItem,
		applyNo = applyNo,
		applyStatus = applyStatus,
		applyStatusRaw = applyStatusRaw,
	)

	private fun reviewIntegrationMessage(
		row: HisOrderJdbcRepository.OrderRow,
		visit: HisVisitLocate?,
		result: String,
		remark: String?,
		actor: AuditActor,
		requestId: String,
	): IntegrationMessage<OrderReviewSubmitData> {
		val generation = requestId.substringAfterLast("-g", "1").toLongOrNull() ?: 1L
		return IntegrationMessage(
			messageId = requestId,
			direction = Direction.OUT,
			messageKind = MessageKind.COMMAND,
			category = IntegrationCategories.ORDER,
			action = OrderActions.REVIEW_SUBMITTED,
			occurredAt = actor.at,
			aggregate = AggregateRef("ORDER", row.hisOrderId, generation),
			subject = SubjectRef(
				patientId = row.patientId ?: visit?.patientId,
				visitId = visit?.visitId,
				visitNo = row.cureNo,
				visitSqNo = visit?.visitSqNo,
				visitTypeCode = visit?.visitTypeCode,
				visitTypeName = visit?.visitTypeName,
				wardCode = visit?.wardCode,
				wardName = visit?.wardName,
				deptCode = visit?.deptCode,
				deptName = visit?.deptName,
				bedNo = visit?.bedNo,
			),
			data = OrderReviewSubmitData(
				orderId = row.hisOrderId,
				reviewGeneration = generation,
				result = ReviewResult.valueOf(result),
				reviewer = Actor(actor.empNo, actor.name),
				submittedAt = actor.at,
				reason = remark,
				comboId = row.comboId,
				recipeId = row.recipeId,
			),
		)
	}

	private fun sortForOrderSheet(rows: List<HisOrderJdbcRepository.OrderRow>): List<HisOrderJdbcRepository.OrderRow> {
		val groups = linkedMapOf<String, MutableList<HisOrderJdbcRepository.OrderRow>>()
		for (row in rows) {
			val key = row.comboId?.trim()?.ifBlank { null } ?: "\u0000${row.hisOrderId}"
			groups.getOrPut(key) { mutableListOf() }.add(row)
		}
		return groups.entries
			.sortedByDescending { e -> e.value.maxOf { it.orderTime ?: Instant.EPOCH } }
			.flatMap { (_, members) ->
				members.sortedWith(
					compareBy<HisOrderJdbcRepository.OrderRow> { it.comboSeq ?: Int.MAX_VALUE }
						.thenBy { it.hisOrderId },
				)
			}
	}

	private fun throwStaleOrder(row: HisOrderJdbcRepository.OrderRow): Nothing {
		if (HisOrderStatuses.blocksNurseReview(row.orderStatus)) {
			throw BizException.conflict("医嘱状态已变化，当前为：${HisOrderStatuses.displayName(row.orderStatus)}")
		}
		throw BizException.conflict("医嘱审核状态已变化，当前为：${OrderReviewStatuses.displayName(row.reviewStatus)}")
	}

	private fun visitLocate(cureNo: String): HisVisitLocate? = visits.visitLocate(cureNo)

	private fun visitSnapshot(cureNo: String): HisVisitLocate? = visitLocate(cureNo)

	private fun assertVisitInScope(user: LoginUser, cureNo: String) {
		val snap = visitSnapshot(cureNo) ?: throw BizException.badRequest("就诊不存在")
		wardScope.assertVisitWardInScope(user, snap.wardCode)
	}

	@Suppress("UNCHECKED_CAST")
	private fun parseComboMembers(raw: String?): List<Map<String, Any?>> {
		val root = parsePayload(raw)
		val members = root[HisTaskPayloadKeys.COMBO_MEMBERS] ?: return emptyList()
		return when (members) {
			is List<*> -> members.mapNotNull { it as? Map<String, Any?> }
			else -> emptyList()
		}
	}

	private fun patchPayloadForMember(raw: String?, member: Map<String, Any?>): String {
		val root = try {
			if (raw.isNullOrBlank()) objectMapper.createObjectNode()
			else objectMapper.readTree(raw).deepCopy() as? com.fasterxml.jackson.databind.node.ObjectNode
				?: objectMapper.createObjectNode()
		} catch (_: Exception) {
			objectMapper.createObjectNode()
		}
		member[HisTaskPayloadKeys.EXEC_PLAN_ID]?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let {
			root.put(HisTaskPayloadKeys.EXEC_PLAN_ID, it)
		}
		member[HisTaskPayloadKeys.HIS_ORDER_ID]?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let {
			root.put(HisTaskPayloadKeys.HIS_ORDER_ID, it)
		}
		member["itemName"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let {
			root.put(HisTaskPayloadKeys.ITEM_NAME, it)
		}
		return objectMapper.writeValueAsString(root)
	}
}

