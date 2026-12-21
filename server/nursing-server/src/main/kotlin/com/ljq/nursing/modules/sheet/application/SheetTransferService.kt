package com.ljq.nursing.modules.sheet.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.sheet.api.dto.CreateSheetRequest
import com.ljq.nursing.modules.sheet.api.dto.SheetExportRequest
import com.ljq.nursing.modules.sheet.api.dto.SheetImportFail
import com.ljq.nursing.modules.sheet.api.dto.SheetImportResult
import com.ljq.nursing.modules.sheet.api.dto.SheetImportSkip
import com.ljq.nursing.modules.sheet.api.dto.SheetTransferItem
import com.ljq.nursing.modules.sheet.api.dto.SheetTransferOption
import com.ljq.nursing.modules.sheet.api.dto.SheetTransferPackage
import com.ljq.nursing.modules.sheet.api.dto.SheetTransferSheet
import com.ljq.nursing.modules.sheet.api.dto.UpdateSheetCeDocumentRequest
import com.ljq.nursing.modules.sheet.api.dto.UpdateSheetRecordCeDocumentRequest
import com.ljq.nursing.modules.sheet.api.dto.UpsertSheetItemOptionRequest
import com.ljq.nursing.modules.sheet.api.dto.UpsertSheetItemRequest
import com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate

/**
 * 文书模板 JSON 导入/导出。
 * 导出剥离 option.id / 审计；导入按 code 去重（已存在则跳过）。
 */
@Service
class SheetTransferService(
	private val sheetService: SheetService,
	private val sheets: SheetJdbcRepository,
	private val objectMapper: ObjectMapper,
	transactionManager: PlatformTransactionManager,
) {
	private val tx = TransactionTemplate(transactionManager)
	fun exportTemplates(request: SheetExportRequest): SheetTransferPackage {
		val codes = request.codes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (codes.isEmpty()) throw BizException.badRequest("请选择要导出的文书")
		val list = codes.map { code ->
			val sheet = sheets.findSheet(code) ?: throw BizException.badRequest("文书不存在：$code")
			val config = sheetService.getConfig(code)
			SheetTransferSheet(
				code = config.code,
				name = config.name,
				category = config.category,
				enabled = config.enabled,
				sortOrder = config.sortOrder,
				tags = config.tags,
				recordVisible = config.recordVisible,
				assessHidden = config.assessHidden,
				extProperties = config.extProperties,
				ceDocument = config.ceDocument,
				recordCeDocument = config.recordCeDocument,
				items = config.items.map { item ->
					SheetTransferItem(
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
						extProperties = item.extProperties,
						options = item.options.orEmpty().map { opt ->
							SheetTransferOption(
								value = opt.value,
								text = opt.text,
								parent = opt.parent,
								sortOrder = opt.sortOrder,
								isDefault = opt.isDefault,
								weightedScore = opt.weightedScore,
								allowAdditional = opt.allowAdditional,
								extProperties = opt.extProperties,
							)
						},
					)
				},
			)
		}
		return SheetTransferPackage(sheets = list)
	}

	fun importTemplates(pkg: SheetTransferPackage, operator: LoginUser): SheetImportResult {
		if (pkg.format != SheetTransferPackage.FORMAT) {
			throw BizException.badRequest("不支持的导入格式：${pkg.format}")
		}
		if (pkg.formatVersion != SheetTransferPackage.FORMAT_VERSION) {
			throw BizException.badRequest("不支持的格式版本：${pkg.formatVersion}")
		}
		if (pkg.sheets.isEmpty()) throw BizException.badRequest("导入包中没有文书")

		val imported = mutableListOf<String>()
		val skipped = mutableListOf<SheetImportSkip>()
		val failed = mutableListOf<SheetImportFail>()

		for (raw in pkg.sheets) {
			val code = raw.code.trim()
			if (code.isEmpty()) {
				failed += SheetImportFail(code = "(空)", reason = "文书编码为空")
				continue
			}
			if (sheets.codeExists(code)) {
				skipped += SheetImportSkip(code = code, reason = "文书编码已存在，已跳过")
				continue
			}
			try {
				importOne(raw.copy(code = code), operator)
				imported += code
			} catch (e: BizException) {
				if (e.code == ApiCodes.CONFLICT) {
					skipped += SheetImportSkip(code = code, reason = e.message ?: "文书编码已存在，已跳过")
				} else {
					failed += SheetImportFail(code = code, reason = e.message ?: "导入失败")
				}
			} catch (e: Exception) {
				failed += SheetImportFail(code = code, reason = e.message ?: "导入失败")
			}
		}

		return SheetImportResult(imported = imported, skipped = skipped, failed = failed)
	}

	/** 单张导入一个事务：任一步失败整体回滚，不留半成品模板。 */
	private fun importOne(sheet: SheetTransferSheet, operator: LoginUser) {
		val code = sheet.code.trim()
		val name = sheet.name.trim()
		if (name.isEmpty()) throw BizException.badRequest("文书名称不能为空")

		tx.executeWithoutResult {
		sheetService.create(
			CreateSheetRequest(
				code = code,
				name = name,
				category = sheet.category,
				sortOrder = sheet.sortOrder,
				tags = sheet.tags,
				recordVisible = sheet.recordVisible,
				assessHidden = sheet.assessHidden,
				extProperties = toJsonString(sheet.extProperties),
			),
			operator,
		)

			if (sheet.enabled == 0) {
				sheetService.updateStatus(code, 0, operator)
			}

			val seenItems = mutableSetOf<String>()
			for (item in sheet.items) {
				val itemCode = item.code.trim()
				if (itemCode.isEmpty()) continue
				if (!seenItems.add(itemCode)) continue
				sheetService.createItem(
					code,
					UpsertSheetItemRequest(
						code = itemCode,
						caption = item.caption.trim().ifBlank { itemCode },
						controlType = item.controlType.trim().ifBlank { "Text" },
						sortOrder = item.sortOrder,
						groupName = item.groupName,
						mappingCode = item.mappingCode,
						optionSourceScript = item.optionSourceScript,
						preloadScript = item.preloadScript,
						triggerFields = item.triggerFields,
						uiExpr = item.uiExpr,
						dataExpr = item.dataExpr,
						onClickScript = item.onClickScript,
						extProperties = toJsonString(item.extProperties),
					),
					operator,
				)

				val seenValues = mutableSetOf<String>()
				for (opt in item.options) {
					val value = opt.value.trim()
					if (value.isEmpty()) continue
					if (!seenValues.add(value)) continue
					val text = opt.text.trim().ifBlank { value }
					sheetService.createOption(
						code,
						itemCode,
						UpsertSheetItemOptionRequest(
							value = value,
							text = text,
							parent = opt.parent,
							sortOrder = opt.sortOrder,
							isDefault = if (opt.isDefault != 0) 1 else 0,
							weightedScore = opt.weightedScore,
							allowAdditional = if (opt.allowAdditional != 0) 1 else 0,
							extProperties = toJsonString(opt.extProperties),
						),
						operator,
					)
				}
			}

			val ce = toJsonString(sheet.ceDocument)
			if (ce != null) {
				sheetService.updateCeDocument(code, UpdateSheetCeDocumentRequest(ceDocument = ce), operator)
			}
			val recordCe = toJsonString(sheet.recordCeDocument)
			if (recordCe != null) {
				sheetService.updateRecordCeDocument(
					code,
					UpdateSheetRecordCeDocumentRequest(recordCeDocument = recordCe),
					operator,
				)
			}
		}
	}

	private fun toJsonString(value: Any?): String? {
		if (value == null) return null
		if (value is String) return value.trim().ifBlank { null }
		return try {
			objectMapper.writeValueAsString(value)
		} catch (_: Exception) {
			null
		}
	}
}
