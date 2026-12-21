package com.ljq.nursing.modules.care.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.modules.qc.api.dto.AdverseEvidenceReqItem

/** 护理措施模板证据要求 ↔ 任务 payload.evidenceForms（与质控同形）。 */
object CareEvidenceReqs {
	const val PAYLOAD_FORMS_KEY = "evidenceForms"

	fun parse(raw: String?, mapper: ObjectMapper): List<AdverseEvidenceReqItem> {
		val text = raw?.trim().orEmpty()
		if (text.isEmpty()) return emptyList()
		val root = try {
			mapper.readTree(text)
		} catch (_: Exception) {
			return emptyList()
		}
		if (!root.isArray) return emptyList()
		return root.mapNotNull { node ->
			if (!node.isObject) return@mapNotNull null
			val name = node.path("name").asText("").trim().ifBlank { "完成证据" }
			AdverseEvidenceReqItem(
				name = name,
				requireNote = node.path("requireNote").asBoolean(false),
				requirePhoto = node.path("requirePhoto").asBoolean(false),
				requireVideo = node.path("requireVideo").asBoolean(false),
				requireFile = node.path("requireFile").asBoolean(false),
			).takeIf {
				it.requireNote || it.requirePhoto || it.requireVideo || it.requireFile
			}
		}
	}

	fun encodeJson(reqs: List<AdverseEvidenceReqItem>?, mapper: ObjectMapper): String? {
		val list = reqs.orEmpty().filter {
			it.requireNote || it.requirePhoto || it.requireVideo || it.requireFile
		}
		if (list.isEmpty()) return null
		return mapper.writeValueAsString(
			list.map { r ->
				mapOf(
					"name" to r.name.trim().ifBlank { "完成证据" },
					"requireNote" to r.requireNote,
					"requirePhoto" to r.requirePhoto,
					"requireVideo" to r.requireVideo,
					"requireFile" to r.requireFile,
				)
			},
		)
	}

	/** 生成写入任务 payload 的 evidenceForms JSON 数组字符串（整包 payload 再包一层）。 */
	fun encodeFormsPayload(reqsRaw: String?, mapper: ObjectMapper): String? {
		val reqs = parse(reqsRaw, mapper)
		if (reqs.isEmpty()) return null
		val formsJson = EvidenceForms.encode(
			reqs.map {
				EvidenceForms.Input(
					name = it.name,
					reqs = AdverseEvidenceForm.Reqs(
						note = it.requireNote,
						photo = it.requirePhoto,
						video = it.requireVideo,
						file = it.requireFile,
					),
				)
			},
			mapper,
		) ?: return null
		return mapper.writeValueAsString(mapOf(PAYLOAD_FORMS_KEY to mapper.readTree(formsJson)))
	}
}
