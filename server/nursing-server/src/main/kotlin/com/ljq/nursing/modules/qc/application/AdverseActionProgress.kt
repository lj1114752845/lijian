package com.ljq.nursing.modules.qc.application

import com.ljq.nursing.modules.care.application.AdverseEvidenceForm
import com.ljq.nursing.modules.care.application.EvidenceForms

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.qc.infra.AdverseActionJdbcRepository
import com.ljq.nursing.modules.upload.infra.UploadResourceJdbcRepository
import org.springframework.stereotype.Component

/**
 * 不良措施完成进度：证据齐（或无证据仅确认）则 DONE。
 */
@Component
class AdverseActionProgress(
	private val actions: AdverseActionJdbcRepository,
	private val uploads: UploadResourceJdbcRepository,
	private val mapper: ObjectMapper,
) {
	fun submitEvidence(
		action: AdverseActionJdbcRepository.Row,
		evidenceKey: String?,
		evidenceData: String?,
		actor: AuditActor,
	) {
		val forms = EvidenceForms.read(action.evidenceForms, mapper)
		if (forms.isEmpty()) {
			if (!evidenceData.isNullOrBlank()) {
				throw BizException.badRequest("本措施无需填写证据")
			}
			maybeFinish(action.id, actor)
			return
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
		actions.saveEvidenceForms(action.id, EvidenceForms.write(next, mapper), actor)
		maybeFinish(action.id, actor)
	}

	fun maybeFinish(actionId: Long, actor: AuditActor) {
		val action = actions.findById(actionId) ?: return
		if (action.status != WorkStatus.PENDING) return
		if (!EvidenceForms.ready(EvidenceForms.read(action.evidenceForms, mapper))) return
		actions.markDone(action.id, actor)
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
