package com.ljq.nursing.modules.skin.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.bedside.api.dto.BedsideStepRequest
import com.ljq.nursing.modules.bedside.application.BedsideFlowConfigService
import com.ljq.nursing.modules.bedside.application.BedsideOutbound
import com.ljq.nursing.modules.bedside.application.BedsideStepHandler
import com.ljq.nursing.modules.bedside.application.BedsideWorkKinds
import com.ljq.nursing.modules.bedside.application.BedsideWorkStatuses
import com.ljq.nursing.modules.bedside.application.payloadExtract
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.his.application.HisTaskPayloadKeys
import com.ljq.nursing.modules.orderexec.application.OrderExecService
import com.ljq.nursing.modules.orderexec.application.outbound.SkinTestPushResult
import com.ljq.nursing.modules.sheet.application.SheetFillCell
import com.ljq.nursing.modules.sheetassessment.application.SheetAssessmentDetailsCodec
import com.ljq.nursing.modules.sheetassessment.infra.SheetAssessmentJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Component

/**
 * 皮试：步骤顺序 / 文书码 / 出站均由流程配置驱动。
 * - 未标记结果步（ui_options.resultStep）：本地闸，写入下一步阶段与文书码后推指针；
 * - 结果步：以 SKIN category + 步骤 action 出站，ACK 后镜像回写并推进；
 *   出站开关只决定推不推 HIS，纯护理皮试照样按结果步归档完成。
 */
@Component
class SkinStepHandler(
	private val works: BedsideWorkJdbcRepository,
	private val flow: BedsideFlowConfigService,
	private val orderExec: OrderExecService,
	private val sheetRecords: SheetAssessmentJdbcRepository,
	private val detailsCodec: SheetAssessmentDetailsCodec,
	private val mapper: ObjectMapper,
) : BedsideStepHandler {
	override val categories: Set<String> = setOf(BedsideWorkKinds.SKIN)

	override fun assertCanComplete(work: BedsideWorkRow, step: BedsideFlowStepRow, operator: LoginUser) {
		if (work.category != BedsideWorkKinds.SKIN) throw BizException.badRequest("非皮试作业")
		if (!BedsideWorkStatuses.canExecute(work.status)) {
			throw BizException.conflict("皮试作业状态不可操作：${WorkStatus.displayName(work.status)}")
		}
	}

	override fun outbound(
		work: BedsideWorkRow,
		step: BedsideFlowStepRow,
		actor: AuditActor,
		req: BedsideStepRequest,
		nextStep: String?,
	): BedsideOutbound? {
		if (!flow.isResultStep(step) || !flow.outboundEnabled(step)) return null
		val extracted = payloadExtract(req.payload)?.mapValues { (_, value) -> value?.toString() }
		val recordId = req.payload?.get("recordId")?.toString()?.trim()?.ifBlank { null }
		return BedsideOutbound {
			orderExec.pushSkinTestResultForBedside(work, actor, extracted, recordId, step.action)
		}
	}

	override fun eventPayload(
		work: BedsideWorkRow,
		step: BedsideFlowStepRow,
		req: BedsideStepRequest,
	): Map<String, Any?> {
		val out = linkedMapOf<String, Any?>()
		req.payload?.let { out.putAll(it) }
		if (flow.isResultStep(step)) {
			val details = reqDetails(work, req.sheetRecordId, req.details)
			if (details.isNotEmpty()) {
				out["result"] = details.entries.associate { (k, v) ->
					k to (v.mappingCode ?: v.text ?: v.value)
				}
			}
		}
		return out
	}

	override fun apply(
		work: BedsideWorkRow,
		step: BedsideFlowStepRow,
		operator: LoginUser,
		req: BedsideStepRequest,
		actor: AuditActor,
		nextStep: String?,
		outboundResult: Any?,
	): Boolean {
		if (!flow.isResultStep(step)) {
			// 中间步：payload.skinPhase / sheetCode 跟下一步配置走，不写死 RESULT。
			val next = nextStep?.let { flow.stepByAction(work.category, work.flowVersion, it) }
			val nextPhase = nextStep?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
				?: step.action.trim().uppercase()
			val payload = advancePayload(work.payload, nextPhase, flow.sheetCode(next))
			works.updatePayload(work.id, payload, actor)
			if (nextStep != null) {
				val n = works.advanceStep(work.id, work.currentAction, nextStep, actor)
				if (n == 0) throw BizException.conflict("作业状态已变化")
			}
			return nextStep == null
		}
		val pushed = outboundResult as? SkinTestPushResult
		// 结果步但流程关闭出站时没有推送结果，按纯护理皮试处理
		if (pushed == null && flow.outboundEnabled(step)) {
			throw BizException.badRequest("皮试结果出站未返回结果")
		}
		pushed?.let { orderExec.applySkinTestMirror(it.outcome, actor) }
		// 结果步之后若还配了步骤，只推指针；终态由 BedsideStepService 在末步统一附加
		if (nextStep != null) {
			val n = works.advanceStep(work.id, work.currentAction, nextStep, actor)
			if (n == 0) throw BizException.conflict("作业状态已变化")
		}
		return nextStep == null
	}

	/** 入参 details 优先；空则按已归档文书 [sheetRecordId] 回读 details_json（须归属本作业就诊）。 */
	private fun reqDetails(
		work: BedsideWorkRow,
		sheetRecordId: String?,
		details: Map<String, SheetFillCell>?,
	): Map<String, SheetFillCell> {
		if (!details.isNullOrEmpty()) return details
		val rid = sheetRecordId?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyMap()
		val record = sheetRecords.findById(rid) ?: throw BizException.badRequest("皮试文书不存在")
		if (!record.cureNo.equals(work.cureNo, ignoreCase = true)) {
			throw BizException.badRequest("皮试文书不属于该患者")
		}
		if (record.status != 2) throw BizException.badRequest("皮试文书未归档")
		return detailsCodec.parseOrEmpty(record.detailsJson).mapValues { (_, cell) ->
			SheetFillCell(value = cell.value, text = cell.text, mappingCode = cell.mappingCode)
		}
	}

	private fun advancePayload(raw: String?, phase: String, sheetCode: String?): String {
		val root = if (raw.isNullOrBlank()) {
			mapper.createObjectNode()
		} else {
			try {
				mapper.readTree(raw) as? ObjectNode ?: mapper.createObjectNode()
			} catch (_: Exception) {
				mapper.createObjectNode()
			}
		}
		root.put(HisTaskPayloadKeys.SKIN_PHASE, phase)
		if (sheetCode != null) root.put("sheetCode", sheetCode)
		return mapper.writeValueAsString(root)
	}
}
