package com.ljq.nursing.modules.qc.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.metadata.domain.MetadataCategories
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
import org.springframework.stereotype.Component

/** 不良事件类型：启用中的元数据 [MetadataCategories.ADVERSE_EVENT_TYPE]。 */
@Component
class AdverseEventTypeCatalog(
	private val metadata: MetadataJdbcRepository,
) {
	data class Ref(val code: String, val label: String)

	fun listEnabled(): List<Ref> =
		metadata.findEnabled(MetadataCategories.ADVERSE_EVENT_TYPE).map { toRef(it) }

	fun findEnabled(code: String?): Ref? {
		val row = metadata.findByCategoryAndCode(MetadataCategories.ADVERSE_EVENT_TYPE, code ?: return null)
			?: return null
		if (row.enabled != 1) return null
		return toRef(row)
	}

	/** 含停用：历史单据展示名。 */
	fun findAny(code: String?): Ref? {
		val row = metadata.findByCategoryAndCode(MetadataCategories.ADVERSE_EVENT_TYPE, code ?: return null)
			?: return null
		return toRef(row)
	}

	fun requireEnabled(code: String?): Ref =
		findEnabled(code)
			?: throw BizException.badRequest("事件类型不正确或未启用: ${code?.trim().orEmpty()}")

	/** 列表筛选项：须为字典中存在的码（含停用，便于查历史）。 */
	fun requireKnown(code: String?): String {
		val ref = findAny(code)
			?: throw BizException.badRequest("事件类型不正确: ${code?.trim().orEmpty()}")
		return ref.code
	}

	fun displayName(code: String?): String {
		val key = code?.trim().orEmpty()
		if (key.isEmpty()) return ""
		return findAny(key)?.label ?: key
	}

	/**
	 * 该事件类型的抽数脚本（元数据 `reserved1`）。按 code 精确匹配（大小写敏感）。
	 * 未配置返回 null，由调用方报错——不回落全局脚本。
	 */
	fun scriptOf(code: String?): String? {
		val key = code?.trim().orEmpty()
		if (key.isEmpty()) return null
		val row = metadata.findByCategoryAndCodeExact(MetadataCategories.ADVERSE_EVENT_TYPE, key)
			?: return null
		return row.reserved1?.trim()?.ifBlank { null }
	}

	/** 落库一律大写 code，避免与 KPI/规则大小写不一致。 */
	private fun toRef(row: MetadataJdbcRepository.MetadataRow) =
		Ref(
			code = row.code.trim().uppercase(),
			label = row.name.trim().ifBlank { row.code.trim().uppercase() },
		)
}
