package com.ljq.nursing.modules.care.application.trigger

/**
 * 文书项单元格的脚本视图。
 *
 * `Item.<项码>` 语法糖与 `Data.details.<项码>` 共用同一份转换，保证两种写法取值一致；
 * 键名保持 `Value / Text / Score / AdditionalText`（存量规则沿用小写无关的惯用写法），
 * 另补 `MappingCode`（此前被丢弃）。
 */
object SheetItemView {
	fun view(code: String, cell: Map<String, Any?>): Map<String, Any?> {
		val value = cell["value"]?.toString()?.trim()?.ifBlank { null }
		val text = cell["text"]?.toString()?.trim()?.ifBlank { null }
		val additional = cell["additionalText"]?.toString()?.trim()?.ifBlank { null }
		val mapping = cell["mappingCode"]?.toString()?.trim()?.ifBlank { null }
		val stored = value ?: text
		// 风险分层项（项码 LEVEL）归一 L/M/H
		val primary =
			if (code.equals("LEVEL", ignoreCase = true) ||
				stored.equals("低危", true) || stored.equals("中危", true) || stored.equals("高危", true)
			) {
				normalizeLevelToken(stored)
			} else {
				stored
			}
		return linkedMapOf(
			"Value" to primary,
			"Text" to text,
			"Score" to cell["score"],
			"AdditionalText" to additional,
			"MappingCode" to mapping,
		)
	}

	/** `Item.<项码>` 视图：Value/Text 皆空视为该项未填，不参与匹配。 */
	fun filledViews(details: Map<String, Map<String, Any?>>): Map<String, Any?> {
		val item = linkedMapOf<String, Any?>()
		for ((code, cell) in details) {
			if (code.isBlank()) continue
			val view = view(code, cell)
			if (view["Value"] == null && view["Text"] == null) continue
			item[code] = view
		}
		return item
	}

	fun normalizeLevelToken(raw: String?): String? {
		val s = raw?.trim()?.ifBlank { null } ?: return null
		return when (s.uppercase()) {
			"L", "低危" -> "L"
			"M", "中危" -> "M"
			"H", "高危" -> "H"
			else -> s
		}
	}
}
