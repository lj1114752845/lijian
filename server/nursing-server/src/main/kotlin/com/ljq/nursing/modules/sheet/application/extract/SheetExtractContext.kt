package com.ljq.nursing.modules.sheet.application.extract
import com.ljq.nursing.modules.sheet.application.SheetFillCell

/**
 * 文书抽数求值上下文：只提供 `Item.<项码>`（Value/Text/Score）。
 * 不组装 ItemMap（mapping 取值已清空）。
 */
object SheetExtractContext {

	fun fromFillCells(
		sheetCode: String,
		recordId: String?,
		cureNo: String?,
		score: String?,
		details: Map<String, SheetFillCell>,
		extra: Map<String, Any?> = emptyMap(),
	): Map<String, Any?> {
		val cells = details.mapValues { (_, c) ->
			linkedMapOf<String, Any?>(
				"value" to c.value,
				"text" to c.text,
				"mappingCode" to c.mappingCode,
			)
		}
		return build(
			sheetCode = sheetCode,
			recordId = recordId,
			cureNo = cureNo,
			score = score,
			cells = cells,
			extra = extra,
		)
	}

	/** details 形态：code → {value,text,mappingCode}。 */
	fun build(
		sheetCode: String,
		recordId: String?,
		cureNo: String?,
		score: String?,
		cells: Map<String, Map<String, Any?>>,
		extra: Map<String, Any?> = emptyMap(),
	): Map<String, Any?> {
		val item = linkedMapOf<String, Any?>()
		for ((code, cell) in cells) {
			if (code.isBlank()) continue
			val view = itemView(cell)
			if (view["Value"] == null && view["Text"] == null) continue
			item[code] = view
		}
		val out = linkedMapOf<String, Any?>(
			"sheetCode" to sheetCode,
			"recordId" to recordId,
			"cureNo" to cureNo,
			"Score" to score,
			"Item" to item,
		)
		out.putAll(extra)
		return out
	}

	private fun itemView(cell: Map<String, Any?>): Map<String, Any?> {
		val value = cell["value"]?.toString()?.trim()?.ifBlank { null }
		val text = cell["text"]?.toString()?.trim()?.ifBlank { null }
		return linkedMapOf(
			"Value" to (value ?: text),
			"Text" to text,
			"Score" to cell["score"],
		)
	}
}
