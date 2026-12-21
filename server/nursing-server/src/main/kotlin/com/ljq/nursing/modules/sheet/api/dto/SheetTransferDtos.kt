package com.ljq.nursing.modules.sheet.api.dto

import java.math.BigDecimal

/** 文书模板跨环境迁移包（JSON）。不含 option.id / 审计字段。 */
data class SheetTransferPackage(
	val format: String = FORMAT,
	val formatVersion: Int = FORMAT_VERSION,
	val sheets: List<SheetTransferSheet> = emptyList(),
) {
	companion object {
		const val FORMAT = "lijian.sheet-template"
		const val FORMAT_VERSION = 1
	}
}

data class SheetTransferSheet(
	val code: String = "",
	val name: String = "",
	val category: String? = null,
	val enabled: Int = 1,
	val sortOrder: Int = 0,
	val tags: String? = null,
	/** 1=护理记录页可见并可查询 */
	val recordVisible: Int = 0,
	/** 1=评估目录与评估历史不可见 */
	val assessHidden: Int = 0,
	val extProperties: Any? = null,
	val ceDocument: Any? = null,
	val recordCeDocument: Any? = null,
	val items: List<SheetTransferItem> = emptyList(),
)

data class SheetTransferItem(
	val code: String = "",
	val caption: String = "",
	val controlType: String = "Text",
	val sortOrder: Int = 0,
	val groupName: String? = null,
	val mappingCode: String? = null,
	val optionSourceScript: String? = null,
	val preloadScript: String? = null,
	val triggerFields: String? = null,
	val uiExpr: String? = null,
	val dataExpr: String? = null,
	val onClickScript: String? = null,
	val extProperties: Any? = null,
	val options: List<SheetTransferOption> = emptyList(),
)

data class SheetTransferOption(
	val value: String = "",
	val text: String = "",
	val parent: String? = null,
	val sortOrder: Int = 0,
	val isDefault: Int = 0,
	val weightedScore: BigDecimal = BigDecimal.ZERO,
	val allowAdditional: Int = 0,
	val extProperties: Any? = null,
)

data class SheetExportRequest(
	/** 要导出的文书 code；空则非法 */
	val codes: List<String> = emptyList(),
)

/** 导入前批量探测编码是否已占用。 */
data class SheetCodesExistsRequest(
	val codes: List<String> = emptyList(),
)

data class SheetCodesExistsResult(
	val existing: List<String> = emptyList(),
)

data class SheetImportSkip(
	val code: String,
	val reason: String,
)

data class SheetImportFail(
	val code: String,
	val reason: String,
)

data class SheetImportResult(
	val imported: List<String> = emptyList(),
	val skipped: List<SheetImportSkip> = emptyList(),
	val failed: List<SheetImportFail> = emptyList(),
)
