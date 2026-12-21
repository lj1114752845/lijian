package com.ljq.nursing.modules.metadata.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.api.PageQuery
import com.ljq.nursing.common.api.PageResult
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.exception.UniqueConflicts
import com.ljq.nursing.common.jsonata.JsonataEval
import com.ljq.nursing.modules.metadata.domain.MetadataCategories
import com.ljq.nursing.modules.metadata.api.dto.CreateMetadataRequest
import com.ljq.nursing.modules.metadata.api.dto.MetadataLookupVo
import com.ljq.nursing.modules.metadata.api.dto.MetadataVo
import com.ljq.nursing.modules.metadata.api.dto.UpdateMetadataRequest
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class MetadataService(
	private val metadata: MetadataJdbcRepository,
	private val jsonata: JsonataEval,
) {
	fun list(category: String?, pageQuery: PageQuery): PageResult<MetadataVo> {
		val total = metadata.countAll(category)
		if (total == 0L) return PageResult.empty(pageQuery)
		val list = metadata.findAll(
			category = category,
			offset = pageQuery.offset,
			limit = pageQuery.pageSize,
		).map { it.toVo() }
		return PageResult.of(list, total, pageQuery)
	}

	/**
	 * 类别下拉：仅库中已有行的 DISTINCT category（单表有数据才出现该类）。
	 * 说明见 docs/元数据类别说明.md（相对 nursing-server）
	 */
	fun listCategories(): List<String> =
		metadata.findDistinctCategories()
			.map { it.trim() }
			.filter { it.isNotEmpty() }
			.distinct()
			.sorted()

	fun listLookup(category: String?): List<MetadataLookupVo> {
		return metadata.findEnabled(category).map { row ->
			MetadataLookupVo(
				id = row.id,
				category = row.category,
				code = row.code,
				name = row.name,
				unit = row.unit,
				sortOrder = row.sortOrder,
				reserved1 = row.reserved1,
				reserved2 = row.reserved2,
			)
		}
	}

	@Transactional
	fun create(request: CreateMetadataRequest, operator: LoginUser): Long {
		val enabled = normalizeEnabled(request.enabled)
		val category = requireCategoryCode(request.category)
		val code = request.code.trim()
		requireAdverseScript(category, request.reserved1)
		if (metadata.existsByCategoryAndCode(category, code)) {
			throw BizException.conflict("同类别下代码已存在")
		}
		return UniqueConflicts.runOrConflict("同类别下代码已存在") {
			metadata.insert(
				enabled = enabled,
				category = category,
				code = code,
				name = request.name.trim(),
				unit = blankToNull(request.unit),
				sortOrder = request.sortOrder,
				reserved1 = blankToNull(request.reserved1),
				reserved2 = blankToNull(request.reserved2),
				remark = blankToNull(request.remark),
				actor = AuditActor.of(operator),
			)
		}
	}

	@Transactional
	fun update(id: Long, request: UpdateMetadataRequest, operator: LoginUser) {
		requireRow(id)
		val enabled = normalizeEnabled(request.enabled)
		val category = requireCategoryCode(request.category)
		val code = request.code.trim()
		requireAdverseScript(category, request.reserved1)
		if (metadata.existsByCategoryAndCode(category, code, excludeId = id)) {
			throw BizException.conflict("同类别下代码已存在")
		}
		UniqueConflicts.runOrConflict("同类别下代码已存在") {
			metadata.update(
				id = id,
				enabled = enabled,
				category = category,
				code = code,
				name = request.name.trim(),
				unit = blankToNull(request.unit),
				sortOrder = request.sortOrder,
				reserved1 = blankToNull(request.reserved1),
				reserved2 = blankToNull(request.reserved2),
				remark = blankToNull(request.remark),
				actor = AuditActor.of(operator),
			)
		}
	}

	@Transactional
	fun updateStatus(id: Long, enabled: Int, operator: LoginUser) {
		requireRow(id)
		metadata.updateStatus(id, normalizeEnabled(enabled), AuditActor.of(operator))
	}

	@Transactional
	fun delete(id: Long) {
		requireRow(id)
		metadata.delete(id)
	}

	private fun requireRow(id: Long): MetadataJdbcRepository.MetadataRow {
		return metadata.findById(id) ?: throw BizException.badRequest("元数据不存在")
	}

	private fun normalizeEnabled(enabled: Int): Int {
		if (enabled != 0 && enabled != 1) throw BizException.badRequest("是否有效不正确")
		return enabled
	}

	/** 类别码仅允许字母、数字、下划线、点、连字符，禁止中文。 */
	private fun requireCategoryCode(raw: String): String {
		val category = raw.trim()
		if (category.isEmpty()) throw BizException.badRequest("请选择类别")
		if (!CATEGORY_CODE_PATTERN.matches(category)) {
			throw BizException.badRequest("类别只能是英文编码（字母/数字/_./-）")
		}
		return category
	}

	private fun blankToNull(value: String?): String? = value?.trim()?.ifBlank { null }

	/**
	 * `ADVERSE_EVENT_TYPE` 的保留1 是该类抽数 JSONata：保存前仅做语法校验，
	 * 非法直接拒绝（避免上线后才在立案时暴露）。允许为空（表示未配置，立案时报错）。
	 */
	private fun requireAdverseScript(category: String, reserved1: String?) {
		if (!category.equals(MetadataCategories.ADVERSE_EVENT_TYPE, ignoreCase = true)) return
		val script = reserved1?.trim().orEmpty()
		if (script.isEmpty()) return
		try {
			jsonata.validate(script)
		} catch (e: Exception) {
			throw BizException.badRequest("抽数脚本（JSONata）语法错误：${e.message}")
		}
	}

	companion object {
		private val CATEGORY_CODE_PATTERN = Regex("^[A-Za-z][A-Za-z0-9_.-]*$")
	}

	private fun MetadataJdbcRepository.MetadataRow.toVo() = MetadataVo(
		id = id,
		enabled = enabled,
		category = category,
		code = code,
		name = name,
		unit = unit,
		sortOrder = sortOrder,
		reserved1 = reserved1,
		reserved2 = reserved2,
		remark = remark,
		createTime = createTime,
		createName = createName,
		updateTime = updateTime,
		updateName = updateName,
	)
}
