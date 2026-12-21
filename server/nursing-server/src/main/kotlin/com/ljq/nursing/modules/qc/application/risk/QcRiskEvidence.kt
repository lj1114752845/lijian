package com.ljq.nursing.modules.qc.application.risk

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.care.application.AdverseEvidenceForm
import com.ljq.nursing.modules.care.application.CareEvidenceReqs
import com.ljq.nursing.modules.care.application.EvidenceForms
import com.ljq.nursing.modules.qc.api.dto.AdverseEvidenceFormVo
import com.ljq.nursing.modules.qc.api.dto.AdverseEvidenceReqItem

/** 高危措施证据编解码共享工具（无状态，ObjectMapper 由调用方传入）。 */
internal object QcRiskEvidence {

	fun evidenceDataToNode(raw: Map<String, Any?>?, objectMapper: ObjectMapper): JsonNode? {
		if (raw == null) return null
		return try {
			objectMapper.valueToTree(raw)
		} catch (_: Exception) {
			throw BizException.badRequest("证据填写不正确")
		}
	}

	/** 已有草稿/已交证据则原样保留，避免编辑措施时重建模板抹掉进度。 */
	fun resolveMeasureEvidenceForms(
		existingRaw: String?,
		reqs: List<AdverseEvidenceReqItem>?,
		objectMapper: ObjectMapper,
	): String? {
		val existing = EvidenceForms.read(existingRaw, objectMapper)
		val hasProgress = existing.any {
			it.status == EvidenceForms.STATUS_DONE ||
				it.status == EvidenceForms.STATUS_DRAFT ||
				!it.data.isNullOrBlank()
		}
		if (hasProgress) return existingRaw
		return encodeEvidenceFormsFromReqs(reqs, objectMapper)
	}

	fun encodeEvidenceFormsFromReqs(reqs: List<AdverseEvidenceReqItem>?, objectMapper: ObjectMapper): String? {
		val list = reqs.orEmpty().filter {
			it.requireNote || it.requirePhoto || it.requireVideo || it.requireFile
		}
		if (list.isEmpty()) return null
		return EvidenceForms.encode(
			list.map {
				EvidenceForms.Input(
					name = it.name.trim().ifBlank { "完成证据" },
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
	}

	fun encodeEvidenceFormsFromTpl(raw: String?, objectMapper: ObjectMapper): String? =
		encodeEvidenceFormsFromReqs(CareEvidenceReqs.parse(raw, objectMapper), objectMapper)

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