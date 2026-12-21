package com.ljq.nursing.modules.handover.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.handover.api.dto.HandPatientModelRuleVo
import com.ljq.nursing.modules.handover.api.dto.HandPatientModelVo
import com.ljq.nursing.modules.handover.api.dto.UpsertHandPatientModelRequest
import com.ljq.nursing.modules.handover.api.dto.UpsertHandPatientModelRuleRequest
import com.ljq.nursing.modules.handover.infra.HandPatientModelJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.dao.DuplicateKeyException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

@Service
class HandPatientModelManageService(
	private val repo: HandPatientModelJdbcRepository,
	private val modelResolver: HandPatientModelResolver,
) {
	private val mapper = jacksonObjectMapper()

	fun listModels(): List<HandPatientModelVo> = repo.findAllModels().map { it.toVo() }

	fun listRules(wardCode: String?): List<HandPatientModelRuleVo> =
		repo.findAllRules(wardCode).map { it.toVo() }

	@Transactional
	fun createModel(user: LoginUser, req: UpsertHandPatientModelRequest): HandPatientModelVo {
		val code = normalizeModelCode(req.code)
		val name = req.name.trim().ifBlank { throw BizException.badRequest("模型名称不能为空") }
		val fieldsJson = normalizeFieldsJson(req.fieldsJson)
		val defaultJson = normalizeDefaultJson(req.defaultJson)
		val enabled = if (req.enabled == 0) 0 else 1
		if (repo.findModelByCode(code) != null) {
			throw BizException.conflict("模型编码已存在：$code")
		}
		val now = LocalDateTime.now()
		val id = try {
			repo.insertModel(
				code = code,
				name = name,
				fieldsJson = fieldsJson,
				defaultJson = defaultJson,
				sortOrder = req.sortOrder,
				enabled = enabled,
				now = now,
				operatorEmp = user.empNo,
				operatorName = user.name,
			)
		} catch (_: DuplicateKeyException) {
			throw BizException.conflict("模型编码已存在：$code")
		}
		return repo.findModelById(id)?.toVo() ?: throw BizException.badRequest("创建失败")
	}

	@Transactional
	fun updateModel(user: LoginUser, id: Long, req: UpsertHandPatientModelRequest): HandPatientModelVo {
		val row = repo.findModelById(id) ?: throw BizException.badRequest("模型不存在")
		val name = req.name.trim().ifBlank { throw BizException.badRequest("模型名称不能为空") }
		val fieldsJson = normalizeFieldsJson(req.fieldsJson)
		val defaultJson = normalizeDefaultJson(req.defaultJson)
		val enabled = if (req.enabled == 0) 0 else 1
		repo.updateModel(
			id = row.id,
			name = name,
			fieldsJson = fieldsJson,
			defaultJson = defaultJson,
			sortOrder = req.sortOrder,
			enabled = enabled,
			now = LocalDateTime.now(),
			operatorEmp = user.empNo,
			operatorName = user.name,
		)
		return repo.findModelById(id)?.toVo() ?: throw BizException.badRequest("更新失败")
	}

	@Transactional
	fun deleteModel(id: Long) {
		val row = repo.findModelById(id) ?: return
		val used = repo.countRulesByModelCode(row.code)
		if (used > 0) {
			throw BizException.badRequest("模型仍被 $used 条匹配规则引用，请先删除或改绑规则")
		}
		repo.deleteModel(id)
	}

	@Transactional
	fun createRule(user: LoginUser, req: UpsertHandPatientModelRuleRequest): HandPatientModelRuleVo {
		val modelCode = normalizeModelCode(req.modelCode)
		ensureModelExists(modelCode)
		val matchJson = normalizeMatchExpr(req.matchJson)
		val wardCode = normalizeWardCode(req.wardCode)
		val enabled = if (req.enabled == 0) 0 else 1
		val now = LocalDateTime.now()
		val id = repo.insertRule(
			modelCode = modelCode,
			priority = req.priority,
			matchJson = matchJson,
			wardCode = wardCode,
			enabled = enabled,
			now = now,
			operatorEmp = user.empNo,
			operatorName = user.name,
		)
		return repo.findRuleById(id)?.toVo() ?: throw BizException.badRequest("创建失败")
	}

	@Transactional
	fun updateRule(user: LoginUser, id: Long, req: UpsertHandPatientModelRuleRequest): HandPatientModelRuleVo {
		repo.findRuleById(id) ?: throw BizException.badRequest("匹配规则不存在")
		val modelCode = normalizeModelCode(req.modelCode)
		ensureModelExists(modelCode)
		val matchJson = normalizeMatchExpr(req.matchJson)
		val wardCode = normalizeWardCode(req.wardCode)
		val enabled = if (req.enabled == 0) 0 else 1
		repo.updateRule(
			id = id,
			modelCode = modelCode,
			priority = req.priority,
			matchJson = matchJson,
			wardCode = wardCode,
			enabled = enabled,
			now = LocalDateTime.now(),
			operatorEmp = user.empNo,
			operatorName = user.name,
		)
		return repo.findRuleById(id)?.toVo() ?: throw BizException.badRequest("更新失败")
	}

	@Transactional
	fun deleteRule(id: Long) {
		repo.deleteRule(id)
	}

	private fun ensureModelExists(code: String) {
		if (repo.findModelByCode(code) == null) {
			throw BizException.badRequest("模型不存在：$code")
		}
	}

	private fun normalizeModelCode(raw: String?): String {
		val code = raw?.trim()?.uppercase().orEmpty()
		if (code.isEmpty()) throw BizException.badRequest("模型编码不能为空")
		if (!CODE_RE.matches(code)) {
			throw BizException.badRequest("模型编码：大写字母开头，字母数字下划线，最长 32")
		}
		return code
	}

	private fun normalizeWardCode(raw: String?): String = raw?.trim().orEmpty()

	internal fun normalizeFieldsJson(raw: String): String {
		val text = raw.trim().ifBlank { "[]" }
		val node = readJson(text) ?: throw BizException.badRequest("fieldsJson 须为合法 JSON")
		if (!node.isArray) throw BizException.badRequest("fieldsJson 须为数组")
		val normalized = mapper.createArrayNode()
		node.forEachIndexed { idx, el ->
			if (!el.isObject) throw BizException.badRequest("fieldsJson[$idx] 须为对象")
			val code = el.path("code").asText("").trim()
			if (code.isEmpty()) throw BizException.badRequest("fieldsJson[$idx].code 不能为空")
			if (code !in ALLOWED_FIELD_CODES) {
				throw BizException.badRequest("fieldsJson[$idx].code 不支持：$code")
			}
			val required = when {
				el.has("required") && !el.get("required").isNull -> el.get("required").asBoolean()
				else -> false
			}
			val obj = mapper.createObjectNode()
			obj.put("code", code)
			obj.put("required", required)
			normalized.add(obj)
		}
		return mapper.writeValueAsString(normalized)
	}

	internal fun normalizeDefaultJson(raw: String?): String? {
		val text = raw?.trim().orEmpty()
		if (text.isEmpty()) return null
		try {
			modelResolver.validateDefaultsExpr(text)
		} catch (ex: IllegalArgumentException) {
			throw BizException.badRequest(ex.message ?: "defaultJson 无效")
		}
		return text
	}

	internal fun normalizeMatchExpr(raw: String?): String {
		val expr = modelResolver.normalizeMatchExpr(raw)
		try {
			modelResolver.validateMatchExpr(expr)
		} catch (ex: Exception) {
			throw BizException.badRequest("matchJson 无效: ${ex.message}")
		}
		return expr
	}

	private fun readJson(text: String): JsonNode? =
		runCatching { mapper.readTree(text) }.getOrNull()

	private fun HandPatientModelJdbcRepository.ModelManageRow.toVo() = HandPatientModelVo(
		id = id,
		code = code,
		name = name,
		fieldsJson = fieldsJson,
		defaultJson = defaultJson,
		sortOrder = sortOrder,
		enabled = enabled,
	)

	private fun HandPatientModelJdbcRepository.RuleManageRow.toVo() = HandPatientModelRuleVo(
		id = id,
		modelCode = modelCode,
		priority = priority,
		matchJson = matchJson,
		wardCode = wardCode,
		enabled = enabled,
	)

	companion object {
		private val CODE_RE = Regex("^[A-Z][A-Z0-9_]{0,31}$")

		/** 与交班病人行落库列对齐 */
		val ALLOWED_FIELD_CODES = HandPatientModelResolver.DEFAULT_FIELD_CODES
	}
}
