package com.ljq.nursing.modules.qc.application

import com.ljq.nursing.modules.care.application.AdverseEvidenceForm
import com.ljq.nursing.modules.care.application.EvidenceForms

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.qc.infra.QcCheckPlanJdbcRepository
import com.ljq.nursing.modules.upload.infra.UploadResourceJdbcRepository
import org.springframework.stereotype.Component

/** 检查问题完成进度：仅证据（无文书）。 */
@Component
class QcCheckIssueProgress(
	private val planRepo: QcCheckPlanJdbcRepository,
	private val uploads: UploadResourceJdbcRepository,
	private val mapper: ObjectMapper,
) {
	fun submitEvidence(
		issue: QcCheckPlanJdbcRepository.IssueRow,
		evidenceKey: String?,
		evidenceData: String?,
		actor: AuditActor,
		doneNote: String? = null,
	) {
		val forms = EvidenceForms.read(issue.evidenceForms, mapper)
		if (forms.isEmpty()) {
			if (!evidenceData.isNullOrBlank()) {
				throw BizException.badRequest("本问题无需填写证据")
			}
			maybeFinish(issue.id, actor, doneNote)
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
		planRepo.saveIssueEvidenceForms(issue.id, EvidenceForms.write(next, mapper), actor)
		maybeFinish(issue.id, actor, doneNote)
	}

	fun maybeFinish(issueId: Long, actor: AuditActor, doneNote: String? = null) {
		val issue = planRepo.findIssueById(issueId) ?: return
		if (issue.status != WorkStatus.PENDING) return
		if (!EvidenceForms.ready(EvidenceForms.read(issue.evidenceForms, mapper))) return
		planRepo.markIssueDone(issue.id, doneNote?.trim()?.ifBlank { null }, actor)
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
