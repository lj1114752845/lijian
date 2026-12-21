package com.ljq.nursing.modules.sheet.domain

/**
 * 元数据 `SHEET_CATEGORY`。
 *
 * 类别只用于分组与维护页展示；是否进护理记录页、是否进评估目录与历史，
 * 由 `lmn_sheet.record_visible` / `assess_hidden` 两个标志决定。
 */
object SheetCategoryCodes {
	const val META_CATEGORY = "SHEET_CATEGORY"
}
