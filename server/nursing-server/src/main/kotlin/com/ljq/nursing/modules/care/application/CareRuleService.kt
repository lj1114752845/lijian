package com.ljq.nursing.modules.care.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.care.api.dto.CareRulePayload
import com.ljq.nursing.modules.care.api.dto.CareRuleRowVo
import com.ljq.nursing.modules.care.api.dto.CareTplLookupVo
import com.ljq.nursing.modules.care.infra.CareRuleJdbcRepository
import com.ljq.nursing.modules.metadata.domain.MetadataCategories
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service

@Service
class CareRuleService(
	private val repo: CareRuleJdbcRepository,
	private val whenEval: CareWhenEvaluator,
	private val riskTags: CareRiskTagCatalog,
	private val metadata: MetadataJdbcRepository,
) {
	fun list(sourceType: String? = null): List<CareRuleRowVo> =
		repo.listAll(sourceType).map { it.toVo() }

	fun listTplLookups(): List<CareTplLookupVo> =
		repo.listTplLookups().map { CareTplLookupVo(it.first, it.second) }

	fun create(payload: CareRulePayload, operator: LoginUser) {
		val code = payload.code?.trim()?.ifBlank { null } ?: throw BizException.badRequest("规则编码不能为空")
		validatePayload(payload)
		if (repo.findByCode(code) != null) throw BizException.badRequest("规则编码已存在")
		repo.insert(payload.toDef(code), AuditActor.of(operator))
	}

	fun update(code: String, payload: CareRulePayload, operator: LoginUser) {
		validatePayload(payload)
		if (repo.findByCode(code) == null) throw BizException.badRequest("规则不存在")
		repo.update(payload.toDef(code), AuditActor.of(operator))
	}

	fun updateStatus(code: String, enabled: Int, operator: LoginUser) {
		if (enabled !in 0..1) throw BizException.badRequest("enabled 须为 0 或 1")
		if (repo.findByCode(code) == null) throw BizException.badRequest("规则不存在")
		repo.updateStatus(code, enabled, AuditActor.of(operator))
	}

	fun delete(code: String) {
		if (repo.findByCode(code) == null) throw BizException.badRequest("规则不存在")
		repo.delete(code)
	}

	private fun validatePayload(payload: CareRulePayload) {
		if (payload.name.isBlank()) throw BizException.badRequest("名称不能为空")
		if (payload.sourceType.isBlank()) throw BizException.badRequest("sourceType 不能为空")
		if (payload.sourceCode.isBlank()) throw BizException.badRequest("sourceCode 不能为空")
		try {
			CareWardScope.normalize(payload.wardScope)
		} catch (ex: Exception) {
			throw BizException.badRequest("wardScope 无效: ${ex.message}")
		}
		try {
			whenEval.validateBranchesConfig(payload.branchesJson)
			validateBranchActionCodes(payload.branchesJson)
		} catch (ex: Exception) {
			throw BizException.badRequest("branchesJson 无效: ${ex.message}")
		}
	}

	/**
	 * then 内：riskTag.code → 启用 RISK_TAG；
	 * createAdverse.eventType → 启用 ADVERSE_EVENT_TYPE。
	 */
	private fun validateBranchActionCodes(branchesJson: String) {
		val branches = whenEval.parseBranches(branchesJson)
		for ((idx, b) in branches.withIndex()) {
			val actions = whenEval.normalizeThenActions(b.thenNode)
			for (a in actions) {
				when (a.type) {
					CareFlowActionTypes.RISK_TAG -> {
						val code = a.raw["code"]?.toString()?.trim().orEmpty()
						if (code.isBlank()) {
							throw IllegalArgumentException("branches[$idx] riskTag.code 不能为空")
						}
						riskTags.requireEnabledCode(code)
					}
					CareFlowActionTypes.CREATE_ADVERSE -> {
						val eventType = a.raw["eventType"]?.toString()?.trim().orEmpty()
						if (eventType.isBlank()) {
							throw IllegalArgumentException("branches[$idx] createAdverse.eventType 不能为空")
						}
						val row = metadata.findByCategoryAndCode(
							MetadataCategories.ADVERSE_EVENT_TYPE,
							eventType,
						)
						if (row == null || row.enabled != 1) {
							throw IllegalArgumentException(
								"branches[$idx] createAdverse.eventType 未在元数据启用: $eventType",
							)
						}
					}
				}
			}
		}
	}

	private fun CareRulePayload.toDef(code: String) = CareRuleDef(
		code = code,
		name = name.trim(),
		sourceType = sourceType.trim(),
		sourceCode = sourceCode.trim(),
		enabled = if (enabled == 0) 0 else 1,
		priority = priority,
		wardScope = CareWardScope.normalize(wardScope),
		branchesJson = branchesJson.trim().ifBlank { "[]" },
	)

	private fun CareRuleDef.toVo() = CareRuleRowVo(
		code = code,
		name = name,
		sourceType = sourceType,
		sourceCode = sourceCode,
		enabled = enabled,
		priority = priority,
		wardScope = wardScope,
		branchesJson = branchesJson,
	)
}
