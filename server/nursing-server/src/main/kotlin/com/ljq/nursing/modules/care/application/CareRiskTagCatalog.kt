package com.ljq.nursing.modules.care.application

import com.ljq.nursing.modules.metadata.domain.MetadataCategories
import com.ljq.nursing.modules.metadata.domain.RiskTagQcFlags
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
import org.springframework.stereotype.Component

/** 风险标字典：一律以启用中的元数据 `RISK_TAG` 为准。 */
@Component
class CareRiskTagCatalog(
	private val metadata: MetadataJdbcRepository,
) {
	fun findEnabled(code: String?): MetadataJdbcRepository.MetadataRow? {
		val key = code?.trim().orEmpty()
		if (key.isEmpty()) return null
		return metadata.findEnabled(MetadataCategories.RISK_TAG)
			.firstOrNull { it.code.equals(key, ignoreCase = true) }
	}

	/** 校验通过则返回规范大写 code；否则抛 IllegalArgumentException。 */
	fun requireEnabledCode(code: String?): String {
		val row = findEnabled(code)
			?: throw IllegalArgumentException("风险标不存在或未启用: ${code?.trim().orEmpty()}（请先在元数据 RISK_TAG 维护）")
		return row.code.trim().uppercase()
	}

	fun displayName(code: String?): String? =
		findEnabled(code)?.name?.trim()?.ifBlank { null }

	/** 启用且 reserved2 标明 QC → 可进质控高危台账。 */
	fun isQcRisk(code: String?): Boolean {
		val row = findEnabled(code) ?: return false
		return RiskTagQcFlags.isQc(row.reserved2)
	}

	/**
	 * 高危个案展示名：优先 `reserved2` 的 `QC:全称`，其次 `unit`，再次短名 `name`。
	 */
	fun qcDisplayName(code: String?): String {
		val row = findEnabled(code) ?: return code?.trim().orEmpty()
		RiskTagQcFlags.fullNameSuffix(row.reserved2)?.let { return it }
		row.unit?.trim()?.ifBlank { null }?.let { return it }
		return row.name.trim().ifBlank { row.code }
	}
}
