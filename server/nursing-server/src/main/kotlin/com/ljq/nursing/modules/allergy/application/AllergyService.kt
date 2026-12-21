package com.ljq.nursing.modules.allergy.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.allergy.api.dto.AllergyVo
import com.ljq.nursing.modules.allergy.api.dto.CreateAllergyRequest
import com.ljq.nursing.modules.allergy.infra.AllergyJdbcRepository
import com.ljq.nursing.modules.bed.application.WardDataScope
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class AllergyService(
	private val allergies: AllergyJdbcRepository,
	private val wardScope: WardDataScope,
	private val metadata: MetadataJdbcRepository,
) {
	companion object {
		const val META_ALLERGY_TYPE = "ALLERGY_TYPE"
	}

	fun listAllergies(user: LoginUser, cureNo: String): List<AllergyVo> {
		val visit = requireVisit(user, cureNo)
		val mrn = visit.medicalRecordNo?.trim()?.takeIf { it.isNotEmpty() }
		val rows = if (mrn != null) allergies.listByMedicalRecordNo(mrn) else allergies.listByCureNo(visit.cureNo)
		return rows.map { it.toVo() }
	}

	/** HIS 入站写入；不经临床 Controller 暴露。 */
	@Transactional
	fun createAllergy(user: LoginUser, req: CreateAllergyRequest): AllergyVo {
		val visit = requireVisit(user, req.cureNo)
		val code = req.allergenCode.trim().ifBlank { throw BizException.badRequest("过敏原编码不能为空") }
		val name = req.allergenName.trim().ifBlank { throw BizException.badRequest("过敏原名称不能为空") }
		val allergyType = req.allergyType?.trim()?.ifBlank { null }?.let { requireMetaCode(META_ALLERGY_TYPE, it, "过敏类型") }
		val mrn = visit.medicalRecordNo?.trim()?.takeIf { it.isNotEmpty() }
			?: throw BizException.badRequest("病案号缺失，无法登记过敏")
		val id = allergies.insert(
			patientId = visit.patientId,
			mrn = mrn,
			cureNo = visit.cureNo,
			allergenCode = code,
			allergenName = name,
			allergyType = allergyType,
			reaction = req.reaction?.trim()?.ifBlank { null },
			severityCode = req.severityCode?.trim()?.ifBlank { null },
			severityName = req.severityName?.trim()?.ifBlank { null },
			actor = AuditActor.of(user),
		)
		return allergies.findById(id)?.toVo() ?: throw BizException.badRequest("创建失败")
	}

	/** HIS 入站作废；不经临床 Controller 暴露。 */
	@Transactional
	fun voidAllergy(user: LoginUser, id: Long) {
		val row = allergies.findById(id) ?: throw BizException.badRequest("过敏记录不存在")
		requireVisit(user, row.cureNo)
		val n = allergies.voidById(id, AuditActor.of(user))
		if (n == 0) throw BizException.conflict("过敏记录已作废")
	}

	private fun requireVisit(user: LoginUser, cureNo: String): AllergyJdbcRepository.VisitContext {
		val cure = cureNo.trim().ifBlank { throw BizException.badRequest("诊疗号不能为空") }
		val visit = allergies.findVisitByCureNo(cure) ?: throw BizException.badRequest("就诊不存在")
		wardScope.assertVisitWardInScope(user, visit.wardCode)
		return visit
	}

	private fun requireMetaCode(category: String, raw: String, label: String): String {
		val code = raw.trim().ifBlank { throw BizException.badRequest("${label}不能为空") }
		val row = metadata.findEnabled(category).firstOrNull { it.code.equals(code, ignoreCase = true) }
			?: throw BizException.badRequest("${label}无效或不在字典中")
		return row.code
	}

	private fun AllergyJdbcRepository.AllergyRow.toVo() = AllergyVo(
		id = id,
		patientId = patientId,
		medicalRecordNo = medicalRecordNo,
		cureNo = cureNo,
		allergenCode = allergenCode,
		allergenName = allergenName,
		allergyType = allergyType,
		reaction = reaction,
		severityCode = severityCode,
		severityName = severityName,
		recordedTime = recordedTime,
		source = source,
	)
}
