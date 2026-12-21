package com.ljq.nursing.modules.qc.application

import com.ljq.nursing.modules.care.application.AdverseEvidenceForm
import com.ljq.nursing.modules.care.application.EvidenceForms

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.qc.infra.QcCheckPlanJdbcRepository
import com.ljq.nursing.modules.upload.infra.UploadResourceJdbcRepository
import org.springframework.stereotype.Component

/** 检查条目（自查）证据完成进度。 */
@Component
class QcCheckItemProgress(
	private val planRepo: QcCheckPlanJdbcRepository,
	private val uploads: UploadResourceJdbcRepository,
	private val mapper: ObjectMapper,
) {
	fun submitEvidence(
		score: QcCheckPlanJdbcRepository.ScoreRow,
		evidenceKey: String?,
		evidenceData: String?,
		actor: AuditActor,
	) {
		val forms = EvidenceForms.read(score.evidenceForms, mapper)
		if (forms.isEmpty()) {
			throw BizException.badRequest("本条目无需填写证据")
		}
		val key = evidenceKey?.trim()?.ifBlank { null }
			?: throw BizException.badRequest("请指定证据编号")
		val idx = forms.indexOfFirst { it.key == key }
		if (idx < 0) throw BizException.badRequest("证据不存在")
		val form = forms[idx]
		val normalized =
			AdverseEvidenceForm.validateAndNormalizeData(
				form.config,
				parseData(evidenceData),
				mapper,
			) { url ->
				uploads.findByUrl(url.trim())?.fileName?.trim()?.takeIf { it.isNotEmpty() }
			}
		val next = forms.toMutableList()
		next[idx] = form.copy(data = normalized, status = EvidenceForms.STATUS_DONE)
		planRepo.saveScoreEvidenceForms(score.id, EvidenceForms.write(next, mapper), actor)
	}

	private fun parseData(raw: String?): com.fasterxml.jackson.databind.JsonNode? {
		val text = raw?.trim().orEmpty()
		if (text.isEmpty()) return null
		return try {
			mapper.readTree(text)
		} catch (_: Exception) {
			throw BizException.badRequest("证据填写不正确")
		}
	}
}
