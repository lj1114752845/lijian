package com.ljq.nursing.modules.sheet.application

/** 文书归档明细快照，供任务完成/出站抽取，不绑文书 DTO。 */
data class SheetFillCell(
	val value: String? = null,
	val text: String? = null,
	val mappingCode: String? = null,
)
