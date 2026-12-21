package com.ljq.nursing.modules.care.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import com.ljq.nursing.common.exception.BizException

/** 一条措施上的多份证据（护理措施 / 质控整改共用）。每份是一张拼好的 SheetConfig。 */
object EvidenceForms {
	/** 与文书记录对齐：1 草稿 / 2 已提交。 */
	const val STATUS_DRAFT = 1
	const val STATUS_DONE = 2

	data class Form(
		val key: String,
		val name: String,
		val config: String,
		val data: String?,
		/** 1 草稿 / 2 已提交；未填为 0。 */
		val status: Int = 0,
	)

	data class Input(
		val name: String,
		val reqs: AdverseEvidenceForm.Reqs,
	)

	fun encode(items: List<Input>, mapper: ObjectMapper): String? {
		if (items.isEmpty()) return null
		if (items.size > 5) throw BizException.badRequest("一份措施最多 5 份证据")
		val forms = items.mapIndexed { index, item ->
			val name = item.name.trim()
			if (name.length > 100) throw BizException.badRequest("子措施名称过长")
			if (!item.reqs.any()) throw BizException.badRequest("证据至少勾选一项")
			Form(
				key = (index + 1).toString(),
				name = name,
				config = AdverseEvidenceForm.buildConfigJson(item.reqs, mapper),
				data = null,
				status = 0,
			)
		}
		return write(forms, mapper)
	}

	fun read(raw: String?, mapper: ObjectMapper): List<Form> {
		val text = raw?.trim().orEmpty()
		if (text.isEmpty()) return emptyList()
		val root = try {
			mapper.readTree(text)
		} catch (_: Exception) {
			throw BizException.badRequest("证据数据不正确")
		}
		if (!root.isArray) throw BizException.badRequest("证据数据不正确")
		return root.mapNotNull { node ->
			if (!node.isObject) return@mapNotNull null
			val key = node.path("key").asText("").trim()
			val name = node.path("name").asText("").trim()
			val configNode = node.get("config") ?: return@mapNotNull null
			if (key.isEmpty() || !configNode.isObject) return@mapNotNull null
			val dataNode = node.get("data")?.takeUnless { it.isNull }
			val data = dataNode?.let { mapper.writeValueAsString(it) }
			val status = when {
				node.has("status") -> node.path("status").asInt(0)
				!data.isNullOrBlank() -> STATUS_DONE
				else -> 0
			}
			Form(
				key = key,
				name = name,
				config = mapper.writeValueAsString(configNode),
				data = data,
				status = status,
			)
		}
	}

	fun write(forms: List<Form>, mapper: ObjectMapper): String? {
		if (forms.isEmpty()) return null
		val arr: ArrayNode = mapper.createArrayNode()
		for (form in forms) {
			val node = mapper.createObjectNode()
			node.put("key", form.key)
			node.put("name", form.name)
			node.set<JsonNode>("config", mapper.readTree(form.config))
			val data = form.data?.trim().orEmpty()
			if (data.isEmpty()) node.putNull("data")
			else node.set<JsonNode>("data", mapper.readTree(data))
			if (form.status == STATUS_DRAFT || form.status == STATUS_DONE) {
				node.put("status", form.status)
			}
			arr.add(node)
		}
		return mapper.writeValueAsString(arr)
	}

	fun ready(forms: List<Form>): Boolean =
		forms.all { it.status == STATUS_DONE && !it.data.isNullOrBlank() }

	/**
	 * 打回：保留已填内容，改为草稿。
	 * 须同步把 data.record.status 从归档(2)改回草稿(1)，否则 SheetForm 仍按归档只读。
	 */
	fun markDraft(forms: List<Form>, mapper: ObjectMapper): List<Form> =
		forms.map { form ->
			if (form.data.isNullOrBlank()) form.copy(status = 0)
			else form.copy(status = STATUS_DRAFT, data = forceRecordDraftStatus(form.data, mapper))
		}

	/** 把 RecordData.record.status 写成草稿；解析失败则原样返回。 */
	fun forceRecordDraftStatus(dataJson: String?, mapper: ObjectMapper): String? {
		val text = dataJson?.trim().orEmpty()
		if (text.isEmpty()) return dataJson
		return try {
			val root = mapper.readTree(text)
			if (!root.isObject) return dataJson
			val record = root.get("record")
			if (record is ObjectNode) {
				record.put("status", STATUS_DRAFT)
			}
			mapper.writeValueAsString(root)
		} catch (_: Exception) {
			dataJson
		}
	}

	fun statusLabel(status: Int): String =
		when (status) {
			STATUS_DRAFT -> "草稿"
			STATUS_DONE -> "已完成"
			else -> "未填"
		}
}
