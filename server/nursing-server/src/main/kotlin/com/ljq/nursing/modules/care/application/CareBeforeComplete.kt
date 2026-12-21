package com.ljq.nursing.modules.care.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.care.api.dto.CareScanStepVo
import com.ljq.nursing.common.exec.TaskExecSpec

/**
 * 护理措施模板完成前置扫码 ↔ 任务 payload.beforeComplete。
 *
 * 列存数组 `[{op,label,expect,scope},…]`；开任务时写入 payload 同键（可空数组）。
 * 任务侧：payload 有该键则认快照，否则回落 TASK.{taskType}。
 */
object CareBeforeComplete {
	const val PAYLOAD_KEY = "beforeComplete"

	fun parse(raw: String?, mapper: ObjectMapper): List<CareScanStepVo> {
		val arr = readArray(raw, mapper) ?: return emptyList()
		val wrapped = mapper.writeValueAsString(mapOf(PAYLOAD_KEY to arr))
		val steps = TaskExecSpec.loadSteps(wrapped) ?: return emptyList()
		return steps.map {
			CareScanStepVo(op = it.op, label = it.label, expect = it.expect, scope = it.scope)
		}
	}

	/** 规范化后写入措施列；空步骤返回 null。 */
	fun encodeJson(steps: List<CareScanStepVo>?, mapper: ObjectMapper): String? {
		val list = steps.orEmpty()
		if (list.isEmpty()) return null
		val wrapped = try {
			TaskExecSpec.normalize(
				mapper.writeValueAsString(
					mapOf(
						PAYLOAD_KEY to list.map {
							linkedMapOf(
								"op" to it.op.ifBlank { "scan" },
								"label" to it.label,
								"expect" to it.expect,
								"scope" to it.scope,
							)
						},
					),
				),
			)
		} catch (ex: BizException) {
			throw ex
		} catch (ex: Exception) {
			throw BizException.badRequest("前置扫码无效: ${ex.message}")
		} ?: return null
		val arr = mapper.readTree(wrapped).get(PAYLOAD_KEY) ?: return null
		return mapper.writeValueAsString(arr)
	}

	/**
	 * 合并证据与前置扫码为任务 payload。
	 * 始终写入 beforeComplete（无配置则为 `[]`），便于 complete/list 优先认任务快照。
	 */
	fun encodeTaskPayload(
		evidenceReqs: String?,
		beforeComplete: String?,
		mapper: ObjectMapper,
	): String {
		val root = mapper.createObjectNode()
		CareEvidenceReqs.encodeFormsPayload(evidenceReqs, mapper)?.let { formsPayload ->
			val node = mapper.readTree(formsPayload)
			if (node is ObjectNode) {
				node.properties().forEach { (k, v) -> root.set<JsonNode>(k, v) }
			}
		}
		val arr = readArray(beforeComplete, mapper) ?: mapper.createArrayNode()
		val wrapped = mapper.writeValueAsString(mapOf(PAYLOAD_KEY to arr))
		val normalized = TaskExecSpec.normalize(wrapped)
		if (normalized != null) {
			root.set<JsonNode>(PAYLOAD_KEY, mapper.readTree(normalized).get(PAYLOAD_KEY))
		} else {
			// 空数组或 normalize 后无步骤：仍写空数组
			val steps = TaskExecSpec.loadSteps(wrapped)
				?: throw BizException.badRequest("前置扫码配置无效")
			if (steps.isNotEmpty()) {
				throw BizException.badRequest("前置扫码配置无效")
			}
			root.putArray(PAYLOAD_KEY)
		}
		return mapper.writeValueAsString(root)
	}

	/**
	 * 从任务 payload 读步骤。
	 * @return null=无键（回落类型配置）；非 null=快照（可空列表）；非法 JSON 键值返回 null 由调用方按类型配置处理，
	 *         若需严格拒绝则用 [loadStepsFromPayloadStrict]。
	 */
	fun loadStepsFromPayload(payload: String?, mapper: ObjectMapper): List<TaskExecSpec.Step>? {
		val text = payload?.trim().orEmpty()
		if (text.isEmpty()) return null
		val root = try {
			mapper.readTree(text)
		} catch (_: Exception) {
			return null
		}
		if (root !is ObjectNode || !root.has(PAYLOAD_KEY)) return null
		val wrapped = mapper.writeValueAsString(mapOf(PAYLOAD_KEY to root.get(PAYLOAD_KEY)))
		return TaskExecSpec.loadSteps(wrapped)
	}

	fun loadStepsFromPayloadStrict(payload: String?, mapper: ObjectMapper): List<TaskExecSpec.Step>? {
		val text = payload?.trim().orEmpty()
		if (text.isEmpty()) return null
		val root = try {
			mapper.readTree(text)
		} catch (_: Exception) {
			return null
		}
		if (root !is ObjectNode || !root.has(PAYLOAD_KEY)) return null
		val wrapped = mapper.writeValueAsString(mapOf(PAYLOAD_KEY to root.get(PAYLOAD_KEY)))
		return TaskExecSpec.loadSteps(wrapped)
			?: throw BizException.badRequest("任务前置扫码快照无效")
	}

	private fun readArray(raw: String?, mapper: ObjectMapper): ArrayNode? {
		val text = raw?.trim().orEmpty()
		if (text.isEmpty() || text == "null") return null
		val node = try {
			mapper.readTree(text)
		} catch (_: Exception) {
			return null
		}
		return when {
			node is ArrayNode -> node
			node is ObjectNode && node.get(PAYLOAD_KEY) is ArrayNode -> node.get(PAYLOAD_KEY) as ArrayNode
			else -> null
		}
	}
}
