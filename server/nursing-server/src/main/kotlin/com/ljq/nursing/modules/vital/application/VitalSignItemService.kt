package com.ljq.nursing.modules.vital.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.vital.api.dto.SaveVitalSignItemRequest
import com.ljq.nursing.modules.vital.api.dto.VitalSignItemVo
import com.ljq.nursing.modules.vital.infra.VitalSignItemJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.LocalDateTime

/**
 * 体温单时点体征配置：
 * - CHART：图内固定项（可停用、配上下限）
 * - EXTRA：扩充项（只录表不进图）
 */
@Service
class VitalSignItemService(
	private val repo: VitalSignItemJdbcRepository,
) {
	companion object {
		const val KIND_CHART = "CHART"
		const val KIND_EXTRA = "EXTRA"
		val KINDS: Set<String> = setOf(KIND_CHART, KIND_EXTRA)

		/** 图内固定码；replace 时必须六项齐全。 */
		val CHART_CODES: List<String> = listOf("temp", "pulse", "hr", "resp", "bp", "pain")

		/** 禁止作 EXTRA 码：图内项 + 状态 + 常见日项目槽。 */
		val RESERVED_CODES: Set<String> = (
			CHART_CODES + listOf(
				"status",
				"intake", "output", "urine", "stool", "drainage", "height", "weight", "allergy",
			)
			).toSet()

		private val CODE_PATTERN = Regex("^[a-z][a-z0-9_]{0,31}$")

		val DEFAULTS: List<VitalSignItemVo> = listOf(
			VitalSignItemVo("temp", "体温", KIND_CHART, "℃", bd("25"), bd("47"), 10, 1),
			VitalSignItemVo("pulse", "脉搏", KIND_CHART, "次/分", bd("10"), bd("300"), 20, 1),
			VitalSignItemVo("hr", "心率", KIND_CHART, "次/分", bd("10"), bd("300"), 30, 1),
			VitalSignItemVo("resp", "呼吸", KIND_CHART, "次/分", bd("0"), bd("120"), 40, 1),
			VitalSignItemVo("bp", "血压", KIND_CHART, "mmHg", bd("0"), bd("300"), 50, 1),
			VitalSignItemVo("pain", "疼痛", KIND_CHART, "分", bd("0"), bd("10"), 60, 1),
		)

		private fun bd(raw: String): BigDecimal = BigDecimal(raw)
	}

	fun listEnabled(): List<VitalSignItemVo> {
		val rows = repo.listEnabled()
		if (rows.isEmpty()) return DEFAULTS
		return rows.map { it.toVo() }
	}

	fun listAll(): List<VitalSignItemVo> {
		val rows = repo.listAll()
		if (rows.isEmpty()) return DEFAULTS.map { it.copy(enabled = 1) }
		return rows.map { it.toVo() }
	}

	fun enabledChartByCode(): Map<String, VitalSignItemVo> =
		listEnabled().filter { it.kind == KIND_CHART }.associateBy { it.code }

	fun enabledExtraByCode(): Map<String, VitalSignItemVo> =
		listEnabled().filter { it.kind == KIND_EXTRA }.associateBy { it.code }

	fun enabledExtraCodes(): Set<String> = enabledExtraByCode().keys

	@Transactional
	fun replaceAll(user: LoginUser, items: List<SaveVitalSignItemRequest>): List<VitalSignItemVo> {
		if (items.isEmpty()) {
			throw BizException.badRequest("体征配置至少保留图内项")
		}
		val seen = linkedSetOf<String>()
		val normalized = items.mapIndexed { index, raw ->
			val code = raw.code.trim().lowercase()
			if (!CODE_PATTERN.matches(code)) {
				throw BizException.badRequest("写入码须为小写字母开头、字母数字下划线，最长 32：$code")
			}
			if (!seen.add(code)) {
				throw BizException.badRequest("体征码重复：$code")
			}
			val kind = raw.kind.trim().uppercase()
			if (kind !in KINDS) {
				throw BizException.badRequest("kind 须为 ${KINDS.joinToString(" / ")}")
			}
			when (kind) {
				KIND_CHART -> {
					if (code !in CHART_CODES) {
						throw BizException.badRequest("图内项码须为 ${CHART_CODES.joinToString(" / ")}")
					}
				}
				KIND_EXTRA -> {
					if (code in RESERVED_CODES) {
						throw BizException.badRequest("扩充项码不可占用保留码：$code")
					}
				}
			}
			val name = raw.name.trim()
			if (name.isEmpty()) throw BizException.badRequest("名称不能为空（$code）")
			val unit = raw.unit?.trim()?.ifBlank { null }
			val enabled = if (raw.enabled == 0) 0 else 1
			val sortOrder = raw.sortOrder ?: ((index + 1) * 10)
			val valueMin = raw.valueMin
			val valueMax = raw.valueMax
			VitalBoundSupport.normalizeBoundPair(valueMin, valueMax, name)
			Normalized(code, name, kind, unit, valueMin, valueMax, sortOrder, enabled)
		}
		val chartCodes = normalized.filter { it.kind == KIND_CHART }.map { it.code }.toSet()
		val missing = CHART_CODES.filter { it !in chartCodes }
		if (missing.isNotEmpty()) {
			throw BizException.badRequest("图内项缺项：${missing.joinToString(" / ")}")
		}
		val actor = AuditActor.of(user)
		val now = LocalDateTime.now()
		repo.deleteAll()
		for (row in normalized) {
			repo.insert(
				code = row.code,
				name = row.name,
				kind = row.kind,
				unit = row.unit,
				valueMin = row.valueMin,
				valueMax = row.valueMax,
				sortOrder = row.sortOrder,
				enabled = row.enabled,
				now = now,
				operatorEmp = actor.empNo,
				operatorName = actor.name,
			)
		}
		return listAll()
	}

	private fun VitalSignItemJdbcRepository.Row.toVo() = VitalSignItemVo(
		code = code.trim().lowercase(),
		name = name.trim().ifBlank { code },
		kind = kind.trim().uppercase(),
		unit = unit?.trim()?.ifBlank { null },
		valueMin = valueMin,
		valueMax = valueMax,
		sortOrder = sortOrder,
		enabled = enabled,
	)

	private data class Normalized(
		val code: String,
		val name: String,
		val kind: String,
		val unit: String?,
		val valueMin: BigDecimal?,
		val valueMax: BigDecimal?,
		val sortOrder: Int,
		val enabled: Int,
	)
}
