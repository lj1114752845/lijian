package com.ljq.nursing.modules.qc.application.check

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.modules.care.application.AdverseEvidenceForm
import com.ljq.nursing.modules.care.application.EvidenceForms
import com.ljq.nursing.modules.qc.api.dto.AdverseEvidenceFormVo
import com.ljq.nursing.modules.qc.api.dto.AdverseEvidenceReqItem
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckScoreRequest

/** 检查模块证据编解码共享工具（无状态，ObjectMapper 由调用方传入）。 */
internal object QcCheckEvidence {

	fun encodeEvidence(reqs: List<AdverseEvidenceReqItem>, objectMapper: ObjectMapper): String? =
		EvidenceForms.encode(
			reqs.map {
				EvidenceForms.Input(
					name = it.name.ifBlank { "现场证据" },
					reqs = AdverseEvidenceForm.Reqs(
						note = it.requireNote,
						photo = it.requirePhoto,
						video = it.requireVideo,
						file = it.requireFile,
					),
				)
			},
			objectMapper,
		)

	/** 检查条目证据要求：空则存 null（不强制）。 */
	fun encodeEvidenceReqs(reqs: List<AdverseEvidenceReqItem>, objectMapper: ObjectMapper): String? {
		if (reqs.isEmpty()) return null
		return objectMapper.writeValueAsString(
			reqs.map {
				mapOf(
					"name" to it.name.ifBlank { "现场证据" },
					"requireNote" to it.requireNote,
					"requirePhoto" to it.requirePhoto,
					"requireVideo" to it.requireVideo,
					"requireFile" to it.requireFile,
				)
			},
		)
	}

	fun parseEvidenceReqs(raw: String?, objectMapper: ObjectMapper): List<AdverseEvidenceReqItem> {
		val text = raw?.trim().orEmpty()
		if (text.isEmpty()) return emptyList()
		return try {
			val node = objectMapper.readTree(text)
			if (!node.isArray || node.isEmpty) return emptyList()
			node.map { n ->
				AdverseEvidenceReqItem(
					name = n.path("name").asText("现场证据"),
					requireNote = n.path("requireNote").asBoolean(false),
					requirePhoto = n.path("requirePhoto").asBoolean(false),
					requireVideo = n.path("requireVideo").asBoolean(false),
					requireFile = n.path("requireFile").asBoolean(false),
				)
			}
		} catch (_: Exception) {
			emptyList()
		}
	}

	/** 整改问题默认证据（问题侧仍可默认要一份；检查条目可不挂证据）。 */
	fun defaultEvidenceReqs(): List<AdverseEvidenceReqItem> =
		listOf(
			AdverseEvidenceReqItem(
				name = "现场证据",
				requireNote = true,
				requirePhoto = true,
			),
		)

	fun mergeScoreEvidence(
		existingRaw: String?,
		req: SaveQcCheckScoreRequest,
		objectMapper: ObjectMapper,
	): String? {
		val dataByKey = req.evidenceDataByKey
		val evidenceReqs = req.evidenceReqs.orEmpty()
		// 已有草稿/已交进度则保留原 forms，避免重传 evidenceReqs 冲掉已交证据
		val existingForms = EvidenceForms.read(existingRaw, objectMapper)
		val hasProgress = existingForms.any {
			it.status == EvidenceForms.STATUS_DONE ||
				it.status == EvidenceForms.STATUS_DRAFT ||
				!it.data.isNullOrBlank()
		}
		if (hasProgress) {
			if (dataByKey.isNullOrEmpty()) return existingRaw
			val forms = existingForms.toMutableList()
			applyEvidenceData(forms, dataByKey, objectMapper)
			return EvidenceForms.write(forms, objectMapper)
		}
		if (evidenceReqs.isNotEmpty()) {
			val encoded = encodeEvidence(evidenceReqs, objectMapper) ?: return existingRaw
			if (dataByKey.isNullOrEmpty()) return encoded
			val forms = EvidenceForms.read(encoded, objectMapper).toMutableList()
			applyEvidenceData(forms, dataByKey, objectMapper)
			return EvidenceForms.write(forms, objectMapper)
		}
		if (dataByKey.isNullOrEmpty()) return existingRaw
		val forms = EvidenceForms.read(existingRaw, objectMapper).toMutableList()
		if (forms.isEmpty()) return existingRaw
		applyEvidenceData(forms, dataByKey, objectMapper)
		return EvidenceForms.write(forms, objectMapper)
	}

	fun applyEvidenceData(
		forms: MutableList<EvidenceForms.Form>,
		dataByKey: Map<String, Any?>,
		objectMapper: ObjectMapper,
	) {
		for ((key, data) in dataByKey) {
			if (data == null) continue
			val idx = forms.indexOfFirst { it.key == key }
			if (idx < 0) continue
			val form = forms[idx]
			// 已落库完成的证据不因草稿回传再校验（避免自查项重校失败）
			if (form.status == EvidenceForms.STATUS_DONE && !form.data.isNullOrBlank()) continue
			val normalized = AdverseEvidenceForm.validateAndNormalizeData(
				form.config,
				objectMapper.valueToTree(data),
				objectMapper,
			) { null }
			forms[idx] = form.copy(data = normalized, status = EvidenceForms.STATUS_DONE)
		}
	}

	fun toEvidenceFormVos(raw: String?, objectMapper: ObjectMapper): List<AdverseEvidenceFormVo> =
		EvidenceForms.read(raw, objectMapper).map { form ->
			AdverseEvidenceFormVo(
				key = form.key,
				name = form.name,
				config = form.config,
				data = form.data,
				labels = AdverseEvidenceForm.reqLabels(form.config, objectMapper),
				hasMedia = AdverseEvidenceForm.hasMediaItems(form.config, objectMapper),
				status = form.status,
				statusLabel = EvidenceForms.statusLabel(form.status),
				done = form.status == EvidenceForms.STATUS_DONE,
			)
		}
}