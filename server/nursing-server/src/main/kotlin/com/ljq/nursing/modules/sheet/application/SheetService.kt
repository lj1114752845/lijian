package com.ljq.nursing.modules.sheet.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.api.PageQuery
import com.ljq.nursing.common.api.PageResult
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.exception.UniqueConflicts
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.modules.sheet.api.dto.CreateSheetRequest
import com.ljq.nursing.modules.sheet.api.dto.SheetConfigItemVo
import com.ljq.nursing.modules.sheet.api.dto.SheetConfigOptionVo
import com.ljq.nursing.modules.sheet.api.dto.SheetConfigVo
import com.ljq.nursing.modules.sheet.api.dto.SheetItemOptionVo
import com.ljq.nursing.modules.sheet.api.dto.SheetItemVo
import com.ljq.nursing.modules.sheet.api.dto.SheetFrequentVo
import com.ljq.nursing.modules.sheet.api.dto.SheetLookupVo
import com.ljq.nursing.modules.sheet.api.dto.SheetSummaryVo
import com.ljq.nursing.modules.sheet.api.dto.UpdateSheetCeDocumentRequest
import com.ljq.nursing.modules.sheet.api.dto.UpdateSheetRecordCeDocumentRequest
import com.ljq.nursing.modules.sheet.api.dto.UpdateSheetRequest
import com.ljq.nursing.modules.sheet.api.dto.UpsertSheetItemOptionRequest
import com.ljq.nursing.modules.sheet.api.dto.UpsertSheetItemRequest
import com.ljq.nursing.modules.sheet.domain.SheetCategoryCodes
import com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository
import com.ljq.nursing.modules.sheet.infra.SheetUsageJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class SheetService(
	private val sheets: SheetJdbcRepository,
	private val metadata: MetadataJdbcRepository,
	private val objectMapper: ObjectMapper,
	private val usage: SheetUsageJdbcRepository,
) {
	companion object {
		const val META_SHEET_CATEGORY = SheetCategoryCodes.META_CATEGORY
		val CONTROL_TYPES = setOf(
			"Text", "Number", "Memo", "Date", "DateTime", "Time", "Bool",
			"Select", "Combobox", "MultiSelect", "Radio", "Checkbox",
			"DataSource", "Hidden", "TableSheet",
		)
		val OPTION_CONTROL_TYPES = setOf(
			"Select", "Combobox", "MultiSelect", "Radio", "Checkbox",
		)
	}

	/**
	 * @param category 普通类别码；null 不限
	 * @param q code / name 模糊搜索
	 */
	fun listSummaries(
		category: String? = null,
		q: String? = null,
		pageQuery: PageQuery,
	): PageResult<SheetSummaryVo> {
		val categoryFilter = category?.trim()?.ifBlank { null }
		val keyword = q?.trim()?.ifBlank { null }
		val total = sheets.countSheets(categoryFilter, keyword)
		if (total == 0L) return PageResult.empty(pageQuery)
		val codes = sheets.findSheetCodes(
			categoryFilter,
			keyword,
			offset = pageQuery.offset,
			limit = pageQuery.pageSize,
		)
		val nameByCode = metadata.findEnabled(META_SHEET_CATEGORY).associate { it.code to it.name }
		val byCode = sheets.findSheetsByCodes(codes).associateBy { it.code }
		val list = codes.mapNotNull { code ->
			val row = byCode[code] ?: return@mapNotNull null
			toSummaryVo(row, nameByCode)
		}
		return PageResult.of(list, total, pageQuery)
	}

	private fun toSummaryVo(
		row: SheetJdbcRepository.SheetRow,
		nameByCode: Map<String, String>,
	): SheetSummaryVo {
		val cat = row.category
		return SheetSummaryVo(
			code = row.code,
			name = row.name,
			category = cat,
			categoryName = cat?.let { nameByCode[it] },
			enabled = row.enabled,
			sortOrder = row.sortOrder,
			tags = row.tags,
			createTime = row.createTime,
			createName = row.createName,
			updateTime = row.updateTime,
			updateName = row.updateName,
		)
	}

	/**
	 * [scope]：ASSESS / RECORD；空 = 全部启用模板。
	 * RECORD 只取「记录可见」文书；ASSESS 排除「评估隐藏」文书；空不过滤。
	 */
	fun listLookup(scope: String? = null): List<SheetLookupVo> {
		val want = SheetKinds.normalizeScope(scope)
		return sheets.findLookupEnabled()
			.filter { want != SheetKinds.RECORD || it.recordVisible == 1 }
			.filter { want != SheetKinds.ASSESS || it.assessHidden == 0 }
			.map {
				SheetLookupVo(
					code = it.code,
					name = it.name,
					category = it.category,
				)
			}
	}

	/**
	 * 当前护士个人常用文书（评估页目录顶部「常用」）。
	 * 仅启用 + 未勾选「评估隐藏」；按次数/最近使用排序。
	 */
	fun listFrequent(user: LoginUser, limit: Int = 8): List<SheetFrequentVo> {
		val emp = user.empNo.trim()
		if (emp.isEmpty()) return emptyList()
		val topN = limit.coerceIn(1, 32)
		val enabledByCode = sheets.findLookupEnabled()
			.filter { it.assessHidden == 0 }
			.associateBy { it.code }
		if (enabledByCode.isEmpty()) return emptyList()
		val out = ArrayList<SheetFrequentVo>(topN)
		for (row in usage.listTopByUser(emp, topN * 3)) {
			val sheet = enabledByCode[row.sheetCode] ?: continue
			out += SheetFrequentVo(
				code = sheet.code,
				name = sheet.name,
				category = sheet.category,
				useCount = row.useCount,
			)
			if (out.size >= topN) break
		}
		return out
	}

	/** 父单评估首次落库后累加个人使用次数。 */
	fun bumpUsage(userCode: String, sheetCode: String) {
		usage.bump(userCode, sheetCode)
	}

	/** 启用文书完整配置（供 /api/lookups）。 */
	fun getEnabledConfig(code: String): SheetConfigVo {
		val key = code.trim()
		if (key.isEmpty()) throw BizException.badRequest("文书编码不能为空")
		val sheet = sheets.findSheet(key)
			?: throw BizException.badRequest("没有可用的启用文书模板")
		if (sheet.enabled != 1) throw BizException.badRequest("没有可用的启用文书模板")
		return getConfig(sheet.code)
	}

	fun findExistingCodes(codes: Collection<String>): List<String> =
		sheets.findExistingCodes(codes)

	@Transactional
	fun create(request: CreateSheetRequest, operator: LoginUser) {
		val code = request.code.trim()
		if (sheets.codeExists(code)) {
			throw BizException.conflict("文书编码已存在")
		}
		val category = requireSheetCategory(request.category)
		validateFlag(request.recordVisible, "记录可见标志不正确")
		validateFlag(request.assessHidden, "评估隐藏标志不正确")
		UniqueConflicts.runOrConflict("文书编码已存在") {
			sheets.insertSheet(
				code = code,
				name = request.name.trim(),
				category = category,
				enabled = 1,
				sortOrder = request.sortOrder,
				tags = request.tags?.trim()?.ifBlank { null },
				recordVisible = request.recordVisible,
				assessHidden = request.assessHidden,
				extProperties = request.extProperties?.trim()?.ifBlank { null },
				actor = AuditActor.of(operator),
			)
		}
	}

	@Transactional
	fun update(code: String, request: UpdateSheetRequest, operator: LoginUser) {
		requireSheet(code)
		val category = requireSheetCategory(request.category)
		validateFlag(request.recordVisible, "记录可见标志不正确")
		validateFlag(request.assessHidden, "评估隐藏标志不正确")
		sheets.updateSheet(
			code = code,
			name = request.name.trim(),
			category = category,
			sortOrder = request.sortOrder,
			tags = request.tags?.trim()?.ifBlank { null },
			recordVisible = request.recordVisible,
			assessHidden = request.assessHidden,
			extProperties = request.extProperties?.trim()?.ifBlank { null },
			actor = AuditActor.of(operator),
		)
	}

	/** 类别必填，且须为启用的 SHEET_CATEGORY；是否进护理记录/评估由两个可见性标志决定。 */
	private fun requireSheetCategory(raw: String?): String {
		val category = raw?.trim().orEmpty()
		if (category.isEmpty()) throw BizException.badRequest("请选择文书分类")
		val ok = metadata.findEnabled(META_SHEET_CATEGORY).any { it.code.equals(category, ignoreCase = true) }
		if (!ok) throw BizException.badRequest("文书分类不存在或已禁用：$category")
		return category
	}

	@Transactional
	fun updateStatus(code: String, enabled: Int, operator: LoginUser) {
		if (enabled != 0 && enabled != 1) throw BizException.badRequest("状态不正确")
		requireSheet(code)
		sheets.updateSheetStatus(code, enabled, AuditActor.of(operator))
	}

	@Transactional
	fun delete(code: String) {
		requireSheet(code)
		if (sheets.countRecords(code) > 0) {
			throw BizException.conflict("该文书已有填写记录，不能删除")
		}
		sheets.deleteSheet(code)
	}

	fun listItems(code: String, pageQuery: PageQuery): PageResult<SheetItemVo> {
		requireSheet(code)
		val total = sheets.countItems(code)
		if (total == 0L) return PageResult.empty(pageQuery)
		val rows = sheets.findItems(code, pageQuery.offset, pageQuery.pageSize)
		val optionCounts = sheets.optionCounts(code, rows.map { it.code })
		val list = rows.map { it.toVo(optionCounts[it.code] ?: 0) }
		return PageResult.of(list, total, pageQuery)
	}

	/** 填写/预览：整份模板（驼峰 + 静态 options）。 */
	fun getConfig(code: String): SheetConfigVo {
		val sheet = requireSheet(code)
		val optionsByItem = sheets.findAllOptions(code).groupBy { it.itemCode }
		val items = sheets.findItems(code).map { item ->
			val staticOk = staticOptionsAllowed(item.controlType, item.optionSourceScript)
			val opts = if (staticOk) {
				optionsByItem[item.code].orEmpty().map { opt ->
					SheetConfigOptionVo(
						value = opt.value,
						text = opt.text,
						parent = opt.parent,
						sortOrder = opt.sortOrder,
						isDefault = opt.isDefault,
						weightedScore = opt.weightedScore,
						allowAdditional = opt.allowAdditional,
						extProperties = parseExtJson(opt.extProperties),
					)
				}
			} else {
				null
			}
			SheetConfigItemVo(
				code = item.code,
				caption = item.caption,
				controlType = item.controlType,
				sortOrder = item.sortOrder,
				groupName = item.groupName,
				mappingCode = item.mappingCode,
				optionSourceScript = item.optionSourceScript,
				preloadScript = item.preloadScript,
				triggerFields = item.triggerFields,
				uiExpr = item.uiExpr,
				dataExpr = item.dataExpr,
				onClickScript = item.onClickScript,
				extProperties = parseExtJson(item.extProperties),
				options = opts,
			)
		}
		return SheetConfigVo(
			code = sheet.code,
			name = sheet.name,
			category = sheet.category,
			enabled = sheet.enabled,
			sortOrder = sheet.sortOrder,
			tags = sheet.tags,
			recordVisible = sheet.recordVisible,
			assessHidden = sheet.assessHidden,
			extProperties = parseExtJson(sheet.extProperties),
			ceDocument = parseJsonValue(sheet.ceDocument) ?: mapOf("main" to emptyList<Any>()),
			recordCeDocument = parseJsonValue(sheet.recordCeDocument),
			items = items,
		)
	}

	@Transactional
	fun updateCeDocument(code: String, request: UpdateSheetCeDocumentRequest, operator: LoginUser) {
		requireSheet(code)
		val raw = request.ceDocument?.trim()?.ifBlank { null }
		if (raw != null) {
			try {
				objectMapper.readTree(raw)
			} catch (_: Exception) {
				throw BizException.badRequest("CE 版式 JSON 无效")
			}
		}
		sheets.updateCeDocument(code, raw, AuditActor.of(operator))
	}

	@Transactional
	fun updateRecordCeDocument(
		code: String,
		request: UpdateSheetRecordCeDocumentRequest,
		operator: LoginUser,
	) {
		requireSheet(code)
		val raw = request.recordCeDocument?.trim()?.ifBlank { null }
		if (raw != null) {
			try {
				objectMapper.readTree(raw)
			} catch (_: Exception) {
				throw BizException.badRequest("记录预览版式 JSON 无效")
			}
		}
		sheets.updateRecordCeDocument(code, raw, AuditActor.of(operator))
	}

	private fun parseExtJson(raw: String?): Any? {
		val text = raw?.trim()?.ifBlank { null } ?: return null
		return try {
			@Suppress("UNCHECKED_CAST")
			objectMapper.readValue(text, Map::class.java) as Map<String, Any?>
		} catch (_: Exception) {
			text
		}
	}

	/** CE document 多为数组；ext 为对象。统一解析为 JSON 树。 */
	private fun parseJsonValue(raw: String?): Any? {
		val text = raw?.trim()?.ifBlank { null } ?: return null
		return try {
			objectMapper.readValue(text, Any::class.java)
		} catch (_: Exception) {
			text
		}
	}

	@Transactional
	fun createItem(code: String, request: UpsertSheetItemRequest, operator: LoginUser) {
		requireSheet(code)
		val itemCode = request.code.trim()
		if (sheets.findItem(code, itemCode) != null) {
			throw BizException.conflict("文书项编码已存在")
		}
		validateControlType(request.controlType)
		UniqueConflicts.runOrConflict("文书项编码已存在") {
			sheets.insertItem(request.toRow(code, itemCode), AuditActor.of(operator))
		}
	}

	@Transactional
	fun updateItem(
		code: String,
		itemCode: String,
		request: UpsertSheetItemRequest,
		operator: LoginUser,
	) {
		requireSheet(code)
		requireItem(code, itemCode)
		val newCode = request.code.trim()
		if (newCode != itemCode) {
			throw BizException.badRequest("字段编码创建后不可修改")
		}
		validateControlType(request.controlType)
		val row = request.toRow(code, itemCode)
		val actor = AuditActor.of(operator)
		sheets.updateItem(row, actor)
		if (!staticOptionsAllowed(row.controlType, row.optionSourceScript)) {
			sheets.deleteOptionsOfItem(code, itemCode)
		}
	}

	@Transactional
	fun deleteItem(code: String, itemCode: String) {
		requireItem(code, itemCode)
		sheets.deleteItem(code, itemCode)
	}

	fun listOptions(code: String, itemCode: String): List<SheetItemOptionVo> {
		val item = requireItem(code, itemCode)
		if (!staticOptionsAllowed(item.controlType, item.optionSourceScript)) {
			return emptyList()
		}
		return sheets.findOptions(code, itemCode).map { it.toVo() }
	}

	@Transactional
	fun createOption(
		code: String,
		itemCode: String,
		request: UpsertSheetItemOptionRequest,
		operator: LoginUser,
	): Long {
		val item = requireItem(code, itemCode)
		ensureStaticOptionsAllowed(item)
		validateFlag(request.isDefault, "默认选中标志不正确")
		validateFlag(request.allowAdditional, "允许补充标志不正确")
		val value = request.value.trim()
		if (sheets.optionValueExists(code, itemCode, value)) {
			throw BizException.conflict("选项编码已存在")
		}
		return UniqueConflicts.runOrConflict("选项编码已存在") {
			sheets.insertOption(
				sheetCode = code,
				itemCode = itemCode,
				value = value,
				text = request.text.trim(),
				parent = request.parent?.trim()?.ifBlank { null },
				sortOrder = request.sortOrder,
				isDefault = request.isDefault,
				weightedScore = request.weightedScore,
				allowAdditional = request.allowAdditional,
				extProperties = request.extProperties?.trim()?.ifBlank { null },
				actor = AuditActor.of(operator),
			)
		}
	}

	@Transactional
	fun updateOption(id: Long, request: UpsertSheetItemOptionRequest, operator: LoginUser) {
		val opt = sheets.findOption(id) ?: throw BizException.badRequest("选项不存在")
		val item = requireItem(opt.sheetCode, opt.itemCode)
		ensureStaticOptionsAllowed(item)
		validateFlag(request.isDefault, "默认选中标志不正确")
		validateFlag(request.allowAdditional, "允许补充标志不正确")
		val value = request.value.trim()
		if (sheets.optionValueExists(opt.sheetCode, opt.itemCode, value, excludeId = id)) {
			throw BizException.conflict("选项编码已存在")
		}
		UniqueConflicts.runOrConflict("选项编码已存在") {
			sheets.updateOption(
				id = id,
				value = value,
				text = request.text.trim(),
				parent = request.parent?.trim()?.ifBlank { null },
				sortOrder = request.sortOrder,
				isDefault = request.isDefault,
				weightedScore = request.weightedScore,
				allowAdditional = request.allowAdditional,
				extProperties = request.extProperties?.trim()?.ifBlank { null },
				actor = AuditActor.of(operator),
			)
		}
	}

	@Transactional
	fun deleteOption(id: Long) {
		val opt = sheets.findOption(id) ?: throw BizException.badRequest("选项不存在")
		sheets.deleteOption(opt.id)
	}

	private fun requireSheet(code: String): SheetJdbcRepository.SheetRow {
		return sheets.findSheet(code) ?: throw BizException.badRequest("文书不存在")
	}

	private fun requireItem(code: String, itemCode: String): SheetJdbcRepository.ItemRow {
		return sheets.findItem(code, itemCode) ?: throw BizException.badRequest("字段不存在")
	}

	private fun ensureStaticOptionsAllowed(item: SheetJdbcRepository.ItemRow) {
		if (!staticOptionsAllowed(item.controlType, item.optionSourceScript)) {
			throw BizException.badRequest("该字段不支持静态选项（控件类型或已配置动态脚本）")
		}
	}

	private fun staticOptionsAllowed(controlType: String, optionSourceScript: String?): Boolean {
		if (controlType !in OPTION_CONTROL_TYPES) return false
		return optionSourceScript.isNullOrBlank()
	}

	private fun validateControlType(type: String) {
		if (type !in CONTROL_TYPES) {
			throw BizException.badRequest("控件类型不正确")
		}
	}

	private fun validateFlag(value: Int, message: String) {
		if (value != 0 && value != 1) throw BizException.badRequest(message)
	}

	private fun UpsertSheetItemRequest.toRow(
		sheetCode: String,
		itemCode: String,
	): SheetJdbcRepository.ItemRow {
		return SheetJdbcRepository.ItemRow(
			sheetCode = sheetCode,
			code = itemCode,
			caption = caption.trim(),
			controlType = controlType.trim(),
			sortOrder = sortOrder,
			groupName = groupName?.trim()?.ifBlank { null },
			mappingCode = mappingCode?.trim()?.ifBlank { null },
			optionSourceScript = optionSourceScript?.trim()?.ifBlank { null },
			preloadScript = preloadScript?.trim()?.ifBlank { null },
			triggerFields = triggerFields?.trim()?.ifBlank { null },
			uiExpr = uiExpr?.trim()?.ifBlank { null },
			dataExpr = dataExpr?.trim()?.ifBlank { null },
			onClickScript = onClickScript?.trim()?.ifBlank { null },
			extProperties = extProperties?.trim()?.ifBlank { null },
		)
	}

	private fun SheetJdbcRepository.ItemRow.toVo(optionCount: Int): SheetItemVo {
		return SheetItemVo(
			sheetCode = sheetCode,
			code = code,
			caption = caption,
			controlType = controlType,
			sortOrder = sortOrder,
			groupName = groupName,
			mappingCode = mappingCode,
			optionSourceScript = optionSourceScript,
			preloadScript = preloadScript,
			triggerFields = triggerFields,
			uiExpr = uiExpr,
			dataExpr = dataExpr,
			onClickScript = onClickScript,
			extProperties = extProperties,
			optionCount = optionCount,
			staticOptionsAllowed = staticOptionsAllowed(controlType, optionSourceScript),
			createTime = createTime,
			createName = createName,
			updateTime = updateTime,
			updateName = updateName,
		)
	}

	private fun SheetJdbcRepository.OptionRow.toVo(): SheetItemOptionVo {
		return SheetItemOptionVo(
			id = id,
			sheetCode = sheetCode,
			itemCode = itemCode,
			value = value,
			text = text,
			parent = parent,
			sortOrder = sortOrder,
			isDefault = isDefault,
			weightedScore = weightedScore,
			allowAdditional = allowAdditional,
			extProperties = extProperties,
			createTime = createTime,
			createName = createName,
			updateTime = updateTime,
			updateName = updateName,
		)
	}
}
