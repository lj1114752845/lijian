package com.ljq.nursing.modules.care.application.action

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import com.ljq.nursing.modules.care.application.trigger.TriggerSource
import com.ljq.nursing.modules.his.application.HisTaskPayloadKeys
import com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository

/** 护理措施载荷共享工具（原 CareRuleEngine 私有 helper，行为不变）。 */
object CarePayloads {
	/**
	 * HIS 入站/出站报文里可继承到派生任务的键：只保留能追溯 HIS 单据的标识。
	 * 报文是整份外部数据（批量报文含其它病人的行、体积可观），不能整份塞进任务行。
	 */
	private val HIS_TRACE_KEYS: Set<String> = setOf(
		HisTaskPayloadKeys.HIS_ORDER_ID,
		HisTaskPayloadKeys.EXEC_PLAN_ID,
		HisTaskPayloadKeys.APPLY_NO,
		HisTaskPayloadKeys.ITEM_NAME,
		HisTaskPayloadKeys.BARCODE,
		HisTaskPayloadKeys.COMBO_ID,
		HisTaskPayloadKeys.SURGERY_ID,
		HisTaskPayloadKeys.SURGERY_NAME,
		HisTaskPayloadKeys.CRITICAL_ID,
		"reportId",
	)

	/**
	 * 派生任务可继承的载荷键；null = 全量继承。
	 *
	 * - `TASK` / `SHEET`：父任务 payload、文书记录都是护理侧数据，直接继承；
	 * - `HIS` / `HIS_OUT`：见 [HIS_TRACE_KEYS]。
	 */
	fun taskPayloadFilter(source: TriggerSource): Collection<String>? = when (source) {
		is TriggerSource.HisInbound, is TriggerSource.HisOutbound -> HIS_TRACE_KEYS
		else -> null
	}

	fun mergePayload(
		mapper: ObjectMapper,
		parentJson: String?,
		parentTaskId: String?,
		copy: Boolean,
		keys: Collection<String>? = null,
	): ObjectNode {
		val root = mapper.createObjectNode()
		if (copy && !parentJson.isNullOrBlank()) {
			try {
				val n = mapper.readTree(parentJson)
				if (n is ObjectNode) {
					n.properties().forEach { (k, v) ->
						if (keys == null || k in keys) root.set<JsonNode>(k, v)
					}
				}
			} catch (_: Exception) {
				// ignore bad parent payload
			}
		}
		if (!parentTaskId.isNullOrBlank()) root.put("parentTaskId", parentTaskId)
		return root
	}

	fun payloadText(mapper: ObjectMapper, payloadJson: String?, key: String): String? {
		if (payloadJson.isNullOrBlank()) return null
		return try {
			mapper.readTree(payloadJson).path(key).asText(null)?.trim()?.ifBlank { null }
		} catch (_: Exception) {
			null
		}
	}

	/** 查不到则 null（文案不回落成 code）。 */
	fun resolveSheetName(sheets: SheetJdbcRepository, code: String): String? {
		val key = code.trim()
		if (key.isEmpty()) return null
		return sheets.findSheet(key)?.name?.trim()?.ifBlank { null }
	}
}