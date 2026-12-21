package com.ljq.nursing.modules.sheet.application.ce
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode

/**
 * 记录模块 CE 预览：横版纸 + 按文书项生成表头表格（仅结构；列宽由配置态拖拽后存库）。
 * extension.recordPreview=1，便于运行时保留 colgroup 并重填数据行。
 */
object SheetRecordCeDocumentBuilder {
	private val mapper = ObjectMapper()

	private val BINDABLE = setOf(
		"Text", "Number", "Memo", "Date", "DateTime", "Time",
		"Bool", "Select", "Combobox", "MultiSelect", "Radio", "Checkbox",
	)

	/** A4 横向：宽×高（px，与 CE 默认竖版 794×1123 对调） */
	const val LANDSCAPE_WIDTH = 1123
	const val LANDSCAPE_HEIGHT = 794

	data class Column(
		val code: String,
		val caption: String,
	)

	fun buildJson(sheetName: String, columns: List<Column>): String {
		val cols = columns
			.map { Column(it.code.trim(), it.caption.trim().ifBlank { it.code.trim() }) }
			.filter { it.code.isNotEmpty() }
		val root = mapper.createObjectNode()
		// 页设置：横版
		val page = root.putObject("page")
		page.put("width", LANDSCAPE_WIDTH)
		page.put("height", LANDSCAPE_HEIGHT)
		val main = root.putArray("main")
		// 文书名由文书页眉展示，此处不再写居中标题
		if (cols.isEmpty()) {
			val label = sheetName.trim().ifBlank { "护理记录" }
			main.add(textNode("（$label 无可展示字段，请先配置文书项）"))
			return mapper.writeValueAsString(root)
		}
		main.add(tableNode(cols))
		return mapper.writeValueAsString(root)
	}

	fun columnsFromFields(fields: List<SheetCeDocumentBuilder.Field>): List<Column> =
		fields
			.filter { it.controlType in BINDABLE }
			.map { Column(it.code, it.caption) }

	private fun tableNode(cols: List<Column>): ObjectNode {
		val table = mapper.createObjectNode()
		table.put("type", "table")
		table.put("value", "")
		table.put("tableToolDisabled", false)
		val ext = table.putObject("extension")
		ext.put("recordPreview", 1)
		val colgroup: ArrayNode = table.putArray("colgroup")
		val w = (ceContentWidth() / cols.size).coerceAtLeast(60)
		for (i in cols.indices) {
			colgroup.addObject().put("width", w)
		}
		val trList = table.putArray("trList")
		val header = trList.addObject()
		header.put("height", 36)
		header.put("pagingRepeat", true)
		val tdList = header.putArray("tdList")
		for (c in cols) {
			val td = tdList.addObject()
			td.put("colspan", 1)
			td.put("rowspan", 1)
			td.put("deletable", false)
			val cell = td.putArray("value")
			cell.addObject().put("value", c.caption.ifBlank { c.code })
		}
		return table
	}

	private fun ceContentWidth(): Int = LANDSCAPE_WIDTH - 100

	private fun textNode(value: String, size: Int? = null, bold: Boolean? = null): ObjectNode {
		val n = mapper.createObjectNode()
		n.put("value", value)
		if (size != null) n.put("size", size)
		if (bold == true) n.put("bold", true)
		return n
	}
}
