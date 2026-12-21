package com.ljq.nursing.modules.care.application.trigger

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import com.ljq.nursing.config.AppTimeZone
import com.ljq.nursing.modules.care.application.CareEventContext
import org.springframework.stereotype.Component
import java.time.Instant

/**
 * 规则脚本上下文构建（唯一出口）。
 *
 * 求值输入只有两层：
 * - 环境键（与触发源无关）：`Patient` / `Visit` / `eventType` / `category` / `action` /
 *   `operatorEmpNo` / `operatorName` / `now`
 * - 文书投影：`Item`（`Data.details` 的归一视图，仅 `SHEET` 源有内容）
 * - 源数据：`Data`，形状随 [TriggerSource] 而定；文书总分读 `Data.score`
 *
 * `now` 是**求值时刻**；判断超时/跨天请用 `Data.at`（事件原始时间）。
 * 同一事件只构建一次（见 CareRuleEngine.dispatch），保证各分支看到同一个 now。
 */
@Component
class TriggerContextBuilder(
	private val objectMapper: ObjectMapper,
) {
	fun build(ctx: CareEventContext): ObjectNode {
		val sheet = ctx.source as? TriggerSource.Sheet
		val root = objectMapper.createObjectNode()
		root.set<ObjectNode>("Data", dataNode(ctx))
		root.set<ObjectNode>("Patient", objectMapper.valueToTree(ctx.patient))
		root.set<ObjectNode>("Visit", objectMapper.valueToTree(ctx.visit))
		root.set<ObjectNode>("Item", objectMapper.valueToTree(SheetItemView.filledViews(sheet?.details.orEmpty())))
		root.put("eventType", ctx.eventType)
		root.put("category", categoryOf(ctx.source))
		root.put("action", actionOf(ctx.source))
		root.put("operatorEmpNo", ctx.operatorEmpNo)
		root.put("operatorName", ctx.operatorName)
		root.put("now", AppTimeZone.formatInstant(Instant.now()))
		return root
	}

	/** 保存校验用的空骨架：字段全缺失，`when` 求值为 null（放行）。 */
	fun emptySkeleton(): ObjectNode = objectMapper.createObjectNode().apply {
		set<ObjectNode>("Data", objectMapper.createObjectNode())
		set<ObjectNode>("Patient", objectMapper.createObjectNode())
		set<ObjectNode>("Visit", objectMapper.createObjectNode())
		set<ObjectNode>("Item", objectMapper.createObjectNode())
		put("eventType", "")
		put("category", "")
		put("action", "")
		put("operatorEmpNo", "")
		put("operatorName", "")
		put("now", AppTimeZone.formatInstant(Instant.now()))
	}

	private fun dataNode(ctx: CareEventContext): ObjectNode = when (val source = ctx.source) {
		is TriggerSource.Sheet -> sheetData(source)
		is TriggerSource.Task -> taskData(source)
		is TriggerSource.HisInbound -> inboundData(source, ctx)
		is TriggerSource.HisOutbound -> outboundData(source)
	}

	private fun sheetData(s: TriggerSource.Sheet): ObjectNode = objectMapper.createObjectNode().apply {
		put("sheetCode", s.sheetCode)
		put("sheetName", s.sheetName)
		put("sheetCategory", s.sheetCategory)
		put("recordId", s.recordId)
		if (s.score == null) putNull("score") else put("score", s.score.toDouble())
		put("at", AppTimeZone.formatInstant(s.at))
		set<ObjectNode>(
			"record",
			objectMapper.createObjectNode().apply {
				putTime("recordTime", s.recordTime)
				putTime("submitTime", s.submitTime)
				putTime("signTime", s.signTime)
				if (s.status != null) put("status", s.status)
				put("signerId", s.signerId)
				put("signerName", s.signerName)
			},
		)
		set<ObjectNode>("details", objectMapper.valueToTree(s.details))
		set<ObjectNode>("qc", objectMapper.valueToTree(s.qc))
	}

	/**
	 * 任务行全字段平铺；`payload` 给解析后的对象（覆盖原始字符串列），
	 * `complete` 给本次完成上下文（凭证/证据/是否超时）。
	 */
	private fun taskData(s: TriggerSource.Task): ObjectNode = objectMapper.createObjectNode().apply {
		val r = s.row
		put("id", r.id)
		put("careItemId", r.careItemId)
		put("taskType", r.taskType)
		put("title", r.title)
		put("content", r.content)
		put("usageText", r.usageText)
		put("freq", r.freq)
		put("status", r.status)
		put("listOpen", r.listOpen)
		putTime("listRankTime", r.listRankTime)
		put("patientId", r.patientId)
		put("visitId", r.visitId)
		put("cureNo", r.cureNo)
		put("wardCode", r.wardCode)
		put("bedNo", r.bedNo)
		put("patientName", r.patientName)
		putTime("planTime", r.planTime)
		putTime("dueTime", r.dueTime)
		put("assigneeEmpNo", r.assigneeEmpNo)
		put("assigneeName", r.assigneeName)
		put("executorEmpNo", r.executorEmpNo)
		put("executorName", r.executorName)
		put("sourceType", r.sourceType)
		put("sourceRefId", r.sourceRefId)
		put("sourceEvent", r.sourceEvent)
		put("sourceRecordId", r.sourceRecordId)
		put("sourceSubCode", r.sourceSubCode)
		put("sheetCode", r.sheetCode)
		putTime("completeTime", r.completeTime)
		put("completeBy", r.completeBy)
		put("completeName", r.completeName)
		putTime("createTime", r.createTime)
		put("createBy", r.createBy)
		put("createName", r.createName)
		putTime("updateTime", r.updateTime)
		put("updateBy", r.updateBy)
		put("updateName", r.updateName)
		put("at", AppTimeZone.formatInstant(s.at))
		set<JsonNode>("payload", parseObject(r.payload))
		set<ObjectNode>(
			"complete",
			objectMapper.createObjectNode().apply {
				put("at", AppTimeZone.formatInstant(s.completeAt))
				put("by", s.completeBy)
				put("name", s.completeName)
				put("overdue", s.overdue)
				set<JsonNode>("proofs", objectMapper.valueToTree(s.proofs))
				put("evidenceKey", s.evidenceKey)
				set<JsonNode>("evidence", objectMapper.valueToTree(s.evidence))
			},
		)
	}

	/**
	 * 入站报文 + 本次触发的就诊身份。
	 *
	 * 一批多就诊的报文（如 ORDER_EXEC_PLAN 按就诊各发一条触发）里，报文本身含多个病人的行；
	 * 身份键必须用**本次触发**的 patientId / visitId / cureNo 覆盖，否则 A 病人的规则会读到
	 * B 病人的诊疗号，甚至把整批当成自己的数据。
	 */
	private fun inboundData(s: TriggerSource.HisInbound, ctx: CareEventContext): ObjectNode {
		val node = objectMapper.valueToTree<ObjectNode>(s.fields)
		node.put("cureNo", ctx.cureNo)
		node.put("patientId", ctx.patientId)
		val visitId = ctx.visitId
		if (visitId.isNullOrBlank()) node.remove("visitId") else node.put("visitId", visitId)
		node.put("at", AppTimeZone.formatInstant(s.at))
		return node
	}

	private fun outboundData(s: TriggerSource.HisOutbound): ObjectNode {
		val node = objectMapper.valueToTree<ObjectNode>(s.body)
		node.put("at", AppTimeZone.formatInstant(s.at))
		node.set<ObjectNode>(
			"response",
			objectMapper.createObjectNode().apply {
				put("status", s.response.status)
				if (s.response.httpStatus != null) put("httpStatus", s.response.httpStatus)
				set<JsonNode>("body", objectMapper.valueToTree(s.response.body))
				put("raw", s.response.raw)
				put("vendorPath", s.response.vendorPath)
				put("errorMsg", s.response.errorMsg)
			},
		)
		return node
	}

	private fun categoryOf(source: TriggerSource): String = when (source) {
		is TriggerSource.HisInbound -> source.category
		is TriggerSource.HisOutbound -> source.category
		else -> ""
	}

	private fun actionOf(source: TriggerSource): String = when (source) {
		is TriggerSource.HisInbound -> source.eventCode
		is TriggerSource.HisOutbound -> source.action
		else -> ""
	}

	/** 任务 payload 列是 JSON 文本：解析成对象；坏 JSON 保留原文。 */
	fun parseObject(raw: String?): JsonNode {
		val text = raw?.trim().orEmpty()
		if (text.isEmpty()) return objectMapper.createObjectNode()
		return try {
			objectMapper.readTree(text)
		} catch (_: Exception) {
			objectMapper.getNodeFactory().textNode(text)
		}
	}

	private fun ObjectNode.putTime(key: String, value: Instant?) {
		if (value != null) put(key, AppTimeZone.formatInstant(value))
	}

	companion object {
		/**
		 * 顶层键——闭合集合。新增键必须显式决策：只有「与触发源无关的环境键」
		 * 和「文书投影」才允许放根上，源数据一律进 `Data`（`Score` 曾因重复于
		 * `Data.score` 且非 SHEET 源恒为 null 被删除）。
		 * 由 `TriggerContextBuilderTest` 守护。
		 */
		val ROOT_KEYS: Set<String> = setOf(
			"Data", "Patient", "Visit", "Item", "eventType", "category", "action",
			"operatorEmpNo", "operatorName", "now",
		)

		/**
		 * `SHEET` 源 `Data` 的键——闭合集合（文书字段集来自配置，故 `details` 内部不定）。
		 * 供 `lintCareRules` 校验脚本拼写；由 `TriggerContextBuilderTest` 守护与 [sheetData] 一致。
		 */
		val SHEET_DATA_KEYS: Set<String> = setOf(
			"sheetCode", "sheetName", "sheetCategory", "recordId", "score", "at", "record", "details", "qc",
		)

		/**
		 * `TASK` 源 `Data` 的键——闭合集合（任务行全列 + payload/complete/at）。
		 * 供 `lintCareRules` 校验脚本拼写；由 `TriggerContextBuilderTest` 守护与 [taskData] 一致。
		 */
		val TASK_DATA_KEYS: Set<String> = setOf(
			"id", "careItemId", "taskType", "title", "content", "usageText", "freq", "status",
			"listOpen", "listRankTime", "patientId", "visitId", "cureNo", "wardCode", "bedNo",
			"patientName", "planTime", "dueTime", "assigneeEmpNo", "assigneeName",
			"executorEmpNo", "executorName", "sourceType", "sourceRefId", "sourceEvent",
			"sourceRecordId", "sourceSubCode", "sheetCode", "completeTime", "completeBy", "completeName",
			"createTime", "createBy", "createName", "updateTime", "updateBy", "updateName",
			"at", "payload", "complete",
		)
	}
}
