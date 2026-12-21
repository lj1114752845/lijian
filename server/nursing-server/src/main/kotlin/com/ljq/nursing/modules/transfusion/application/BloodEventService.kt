package com.ljq.nursing.modules.transfusion.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.his.domain.HisOutboundPushResult
import com.ljq.nursing.modules.his.domain.HisOutboundStatus
import com.ljq.nursing.modules.orderexec.application.OrderExecService
import com.ljq.nursing.modules.transfusion.api.dto.BloodEventVo
import com.ljq.nursing.modules.transfusion.infra.BloodBagJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodEventJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodFlowStepJdbcRepository
import org.springframework.stereotype.Service
import java.time.Instant

/**
 * 输血事件落库 + 出站（动态 action 即出站动作；HIS 编码由 adapter 转换）。
 * 幂等键与 HIS requestId 统一为 BE-BAG:{bagId}:{action}。
 * [pushConfigured] 必须在本地事务外调用；[recordConfigured] 只回放 ACK 或在同一短事务内记 LOCAL。
 */
@Service
class BloodEventService(
	private val events: BloodEventJdbcRepository,
	private val orderExec: OrderExecService,
	private val mapper: ObjectMapper,
	private val flow: BloodFlowConfigService,
) {
	/** 事务外投递；仅 SUCCESS/DUPLICATE 返回，其余直接抛错且不落业务事件。 */
	fun pushOnly(
		bag: BloodBagJdbcRepository.BagRow,
		action: String,
		actor: AuditActor,
		actionName: String = BloodEventCodes.name(action),
		otherEmpNo: String? = null,
		otherName: String? = null,
		payload: Map<String, Any?> = emptyMap(),
		remark: String? = null,
		eventAt: Instant = actor.at,
	): HisOutboundPushResult {
		val result = pushEvent(bag, action, actionName, actor, otherEmpNo, otherName, payload, remark, eventAt)
		HisOutboundStatus.requireAck(result, "输血事件回写失败")
		return result
	}

	/** 按动作配置决定是否出站；调用点必须位于本地事务之外。 */
	fun pushConfigured(
		bag: BloodBagJdbcRepository.BagRow,
		step: BloodFlowStepJdbcRepository.StepRow,
		actor: AuditActor,
		otherEmpNo: String? = null,
		otherName: String? = null,
		payload: Map<String, Any?> = emptyMap(),
		remark: String? = null,
		eventAt: Instant = actor.at,
	): HisOutboundPushResult? = if (shouldPush(step)) {
		pushOnly(
			bag = bag,
			action = step.action,
			actionName = step.actionName,
			actor = actor,
			otherEmpNo = otherEmpNo,
			otherName = otherName,
			payload = payload,
			remark = remark,
			eventAt = eventAt,
		)
	} else {
		null
	}

	/**
	 * 回放已取得的 HIS ACK；禁止在此方法内远程调用。
	 * 规则回调注册到当前本地事务 afterCommit；事件与业务推进由调用方放在同一短事务。
	 */
	fun recordAndPush(
		bag: BloodBagJdbcRepository.BagRow,
		action: String,
		actor: AuditActor,
		pushed: HisOutboundPushResult,
		actionName: String = BloodEventCodes.name(action),
		otherEmpNo: String? = null,
		otherName: String? = null,
		payload: Map<String, Any?> = emptyMap(),
		remark: String? = null,
		eventAt: Instant = actor.at,
	): BloodEventJdbcRepository.EventRow {
		val normalizedAction = action.trim().uppercase()
		val key = BloodEventCodes.bagSubjectKey(bag.id, normalizedAction)
		HisOutboundStatus.requireAck(pushed, "输血事件回写失败")
		val requestId = requireNotNull(pushed.requestId) { "HIS 已确认但出站结果缺少 requestId" }
		require(requestId == key) { "输血出站 requestId 与本地幂等键不一致：$requestId" }
		events.findBySubjectKey(key)?.let { existing ->
			if (existing.outboundStatus != BloodEventStatuses.SUCCESS || existing.requestId != key) {
				throw BizException.conflict("同一输血动作已存在非 HIS 成功事件或幂等号不一致，不能复用本次回写结果")
			}
			return existing
		}
		val rowId = try {
			events.insert(
				BloodEventJdbcRepository.Insert(
					transfusionId = bag.transfusionId,
					bagId = bag.id,
					category = BloodFlowConfigService.CATEGORY,
					action = normalizedAction,
					actionName = actionName,
					eventAt = eventAt,
					operEmpNo = actor.empNo,
					operName = actor.name,
					otherEmpNo = otherEmpNo,
					otherName = otherName,
					payloadJson = toJson(payload),
					requestId = requestId,
					outboundStatus = BloodEventStatuses.SUCCESS,
					hisAck = pushed.status,
				),
				actor,
			)
		} catch (_: org.springframework.dao.DuplicateKeyException) {
			val existing = events.findBySubjectKey(key) ?: error("输血事件落库失败")
			if (existing.outboundStatus != BloodEventStatuses.SUCCESS || existing.requestId != requestId) {
				throw BizException.conflict("同一输血动作已存在非 HIS 成功事件，不能复用本次回写结果")
			}
			return existing
		}
		pushed.publishAfterCommit()
		return events.findById(rowId) ?: error("输血事件落库失败")
	}

	/** 同一短事务内按配置记事件：HIS ACK 或明确 LOCAL，二者不会混淆。 */
	fun recordConfigured(
		bag: BloodBagJdbcRepository.BagRow,
		step: BloodFlowStepJdbcRepository.StepRow,
		actor: AuditActor,
		pushed: HisOutboundPushResult?,
		otherEmpNo: String? = null,
		otherName: String? = null,
		payload: Map<String, Any?> = emptyMap(),
		remark: String? = null,
		eventAt: Instant = actor.at,
	): BloodEventJdbcRepository.EventRow = if (pushed != null) {
		recordAndPush(
			bag = bag,
			action = step.action,
			actionName = step.actionName,
			actor = actor,
			pushed = pushed,
			otherEmpNo = otherEmpNo,
			otherName = otherName,
			payload = payload,
			remark = remark,
			eventAt = eventAt,
		)
	} else {
		// 推送在事务外、落库在事务内；以实际 ACK 结果为准，避免两次读开关不一致。
		require(!shouldPush(step)) { "HIS 回写动作缺少 ACK 结果" }
		recordLocal(
			bag = bag,
			action = step.action,
			actionName = step.actionName,
			actor = actor,
			payload = payload,
			otherEmpNo = otherEmpNo,
			otherName = otherName,
			remark = remark,
			eventAt = eventAt,
		)
	}

	fun listByCase(transfusionId: String): List<BloodEventVo> =
		events.listByCase(transfusionId).map { toVo(it) }

	/** 只记本地事件、不出站（如取消输血：HIRP014 无对应事件）。 */
	fun recordLocal(
		bag: BloodBagJdbcRepository.BagRow,
		action: String,
		actor: AuditActor,
		actionName: String = BloodEventCodes.name(action),
		payload: Map<String, Any?> = emptyMap(),
		otherEmpNo: String? = null,
		otherName: String? = null,
		remark: String? = null,
		eventAt: Instant = actor.at,
	): BloodEventJdbcRepository.EventRow {
		val normalizedAction = action.trim().uppercase()
		val key = BloodEventCodes.bagSubjectKey(bag.id, normalizedAction)
		events.findBySubjectKey(key)?.let { return it }
		val body = if (remark.isNullOrBlank()) {
			payload
		} else {
			payload + ("remark" to remark.trim())
		}
		val id = try {
			events.insert(
				BloodEventJdbcRepository.Insert(
					transfusionId = bag.transfusionId,
					bagId = bag.id,
					category = BloodFlowConfigService.CATEGORY,
					action = normalizedAction,
					actionName = actionName,
					eventAt = eventAt,
					operEmpNo = actor.empNo,
					operName = actor.name,
					otherEmpNo = otherEmpNo,
					otherName = otherName,
					payloadJson = toJson(body),
					outboundStatus = BloodEventStatuses.LOCAL,
					requestId = key,
				),
				actor,
			)
		} catch (_: org.springframework.dao.DuplicateKeyException) {
			return events.findBySubjectKey(key) ?: error("输血事件落库失败")
		}
		return events.findById(id) ?: error("输血事件落库失败")
	}

	fun findByBagAndAction(bagId: String, action: String): BloodEventJdbcRepository.EventRow? =
		events.findByBagAndAction(bagId, action)

	fun toVo(row: BloodEventJdbcRepository.EventRow): BloodEventVo =
		BloodEventVo(
			id = row.id,
			transfusionId = row.transfusionId,
			bagId = row.bagId,
			category = row.category,
			action = row.action,
			actionName = row.actionName,
			eventAt = row.eventAt,
			operEmpNo = row.operEmpNo,
			operName = row.operName,
			otherEmpNo = row.otherEmpNo,
			otherName = row.otherName,
			payload = parseJson(row.payloadJson),
			outboundStatus = row.outboundStatus,
			requestId = row.requestId,
		)

	/** 单步开关与流程配置的出站开关取与。 */
	private fun shouldPush(step: BloodFlowStepJdbcRepository.StepRow): Boolean =
		flow.outboundEnabled(step)

	private fun pushEvent(
		bag: BloodBagJdbcRepository.BagRow,
		action: String,
		actionName: String,
		actor: AuditActor,
		otherEmpNo: String?,
		otherName: String?,
		payload: Map<String, Any?>,
		remark: String?,
		eventAt: Instant,
	): HisOutboundPushResult = orderExec.pushBloodEvent(
		transfusionId = bag.transfusionId,
		bagId = bag.id,
		cureNo = bag.cureNo,
		patientId = bag.patientId,
		bagNo = bag.bagNo,
		requestNo = bag.requestNo,
		donationCode = bag.donationCode,
		issueNo = bag.issueNo,
		outStoreNo = bag.outStoreNo,
		action = action.trim(),
		actionName = actionName,
		eventAt = eventAt,
		actor = actor,
		otherEmpNo = otherEmpNo,
		otherName = otherName,
		payload = payload,
		remark = remark,
	)

	private fun toJson(value: Map<String, Any?>): String? =
		if (value.isEmpty()) null else try {
			mapper.writeValueAsString(value)
		} catch (_: Exception) {
			null
		}

	private fun parseJson(raw: String?): Map<String, Any?>? {
		if (raw.isNullOrBlank()) return null
		return try {
			@Suppress("UNCHECKED_CAST")
			mapper.readValue(raw, Map::class.java) as Map<String, Any?>
		} catch (_: Exception) {
			null
		}
	}
}
