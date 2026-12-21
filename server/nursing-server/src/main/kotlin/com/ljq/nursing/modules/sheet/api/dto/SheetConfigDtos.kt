package com.ljq.nursing.modules.sheet.api.dto

import java.math.BigDecimal

/**
 * 填写端 / 预览用完整模板（驼峰，对齐 @sheet/core SheetConfigData）。
 * 文书无版本：按 code 取当前模板。
 */
data class SheetConfigVo(
	val code: String,
	val name: String,
	val category: String? = null,
	val enabled: Int = 1,
	val sortOrder: Int = 0,
	val tags: String? = null,
	/** 1=护理记录页可见并可查询 */
	val recordVisible: Int = 0,
	/** 1=评估目录与评估历史不可见 */
	val assessHidden: Int = 0,
	val extProperties: Any? = null,
	/** CE 版式（canvas-editor document）；无则 [] */
	val ceDocument: Any? = null,
	/** 记录模块 CE 预览版式；未配置为 null（前端按文书项生成默认表） */
	val recordCeDocument: Any? = null,
	val items: List<SheetConfigItemVo> = emptyList(),
)

data class SheetConfigItemVo(
	val code: String,
	val caption: String,
	val controlType: String,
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
	val options: List<SheetConfigOptionVo>? = null,
)

data class SheetConfigOptionVo(
	val value: String,
	val text: String,
	val parent: String? = null,
	val sortOrder: Int = 0,
	val isDefault: Int = 0,
	val weightedScore: BigDecimal = BigDecimal.ZERO,
	val allowAdditional: Int = 0,
	val extProperties: Any? = null,
)
