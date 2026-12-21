package com.ljq.nursing.modules.sheet.application.ce
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode

/**
 * 由 SheetItem 生成 CE 版式 JSON（canvas-editor getValue().data）。
 *
 * 版式对齐 [sheet/ce-demo](sheet/ce-demo/src/sample.ts) 的纸质问卷风格（类似好的 Markdown）：
 * - 文书名居中标题由「文书页眉」承担，正文不再写顶栏大标题
 * - `【分组】` 小标题，组间空行
 * - 流式「标签：控件」，短字段尽量同行配对
 * - 长文/多选/宽选项独占一行
 * - **不用**灰底表格（表格像后台表单，不像纸质文书）
 *
 * conceptId = item.code，对齐 @sheet/core `buildInsertPayloadForItem`。
 */
object SheetCeDocumentBuilder {
	private val mapper = ObjectMapper()

	private val BINDABLE = setOf(
		"Text", "Number", "Memo", "Date", "DateTime", "Time",
		"Bool", "Select", "Combobox", "MultiSelect", "Radio", "Checkbox",
	)

	data class Field(
		val code: String,
		val caption: String,
		val controlType: String,
		val groupName: String? = null,
		val options: List<Pair<String, String>> = emptyList(),
		/** 强制独占一行（与种子 Item.fullRow / ext FullRow 对齐） */
		val fullRow: Boolean = false,
		/** 后置文本/单位（CE control.postText，随 hide 隐藏） */
		val unit: String? = null,
	)

	/** 页眉信息行槽位：与宿主 web/nursing defaultHeader.ts 同口径（PascalCase $Param） */
	private val HEADER_SLOTS = listOf(
		"姓名" to "PatientName", "性别" to "Gender", "年龄" to "AgeText",
		"病区" to "WardName", "床号" to "BedNo", "诊疗号" to "CureNo",
	)

	/** 默认页眉：居中 {{SheetName}} 标题 + 信息行；末尾不留空段落（页眉高度下推正文） */
	private fun defaultHeader(): ArrayNode {
		val header = mapper.createArrayNode()
		val title = header.addObject()
		title.put("value", "{{SheetName}}")
		title.put("size", 18)
		title.put("bold", true)
		title.put("rowFlex", "center")
		header.addObject().put("value", "\n")
		HEADER_SLOTS.forEachIndexed { idx, (label, key) ->
			if (idx > 0) header.addObject().put("value", "　　")
			header.addObject().put("value", "$label ")
			header.addObject().put("value", "{{$key}}")
		}
		return header
	}

	fun buildJson(sheetName: String, fields: List<Field>): String {
		val root = mapper.createObjectNode()
		// 居中文书名由文书页眉承担，正文从分组起排；页眉随版式落库（每页重复）
		root.set<ArrayNode>("header", defaultHeader())
		val main = root.putArray("main")

		val bindable = fields.filter { it.controlType in BINDABLE }
		if (bindable.isEmpty()) {
			val label = sheetName.trim().ifBlank { "文书" }
			main.add(textNode("（$label 无可绑字段，请在版式设计器中插入）"))
			return mapper.writeValueAsString(root)
		}

		val groups = LinkedHashMap<String, MutableList<Field>>()
		for (f in bindable) {
			val g = f.groupName?.trim()?.takeIf { it.isNotEmpty() } ?: "表单"
			groups.getOrPut(g) { ArrayList() }.add(f)
		}

		var firstGroup = true
		for ((groupName, groupFields) in groups) {
			if (!firstGroup) {
				main.add(textNode("\n"))
			}
			firstGroup = false
			main.add(textNode("【$groupName】", size = 13, bold = true))
			main.add(textNode("\n"))
			appendGroupFlow(main, groupFields)
		}

		return mapper.writeValueAsString(root)
	}

	/**
	 * 流式排版（同 ce-demo）：
	 * - 独占行：标签：控件\\n
	 * - 可配对：标签：控件␠␠标签：控件\\n
	 */
	private fun appendGroupFlow(main: ArrayNode, fields: List<Field>) {
		var i = 0
		while (i < fields.size) {
			val f = fields[i]
			if (needsOwnLine(f)) {
				appendLabeledControl(main, f)
				main.add(textNode("\n"))
				i++
				continue
			}
			val next = fields.getOrNull(i + 1)
			if (next != null && !needsOwnLine(next)) {
				appendLabeledControl(main, f)
				main.add(textNode("  "))
				appendLabeledControl(main, next)
				main.add(textNode("\n"))
				i += 2
			} else {
				appendLabeledControl(main, f)
				main.add(textNode("\n"))
				i++
			}
		}
	}

	private fun appendLabeledControl(main: ArrayNode, f: Field) {
		// 方案A：caption 收进 control.preText，随 control.hide 一起隐藏（不再独立文本节点）
		main.add(controlNode(f))
	}

	/** Memo / 展开选项类 / 显式 fullRow → 独占一行，避免与短字段挤在一起。 */
	private fun needsOwnLine(f: Field): Boolean {
		if (f.fullRow) return true
		return when (f.controlType) {
			// 展开型：选项横排，必须独占一行
			"Memo", "Radio", "Checkbox", "MultiSelect", "Bool" -> true
			// 下拉可与短文本同行；选项特别多时也独行更清晰
			"Select" -> f.options.size > 6
			else -> false
		}
	}

	private fun textNode(value: String, size: Int? = null, bold: Boolean? = null): ObjectNode {
		val n = mapper.createObjectNode()
		n.put("value", value)
		if (size != null) n.put("size", size)
		if (bold == true) n.put("bold", true)
		return n
	}

	private fun controlNode(f: Field): ObjectNode {
		val el = mapper.createObjectNode()
		el.put("type", "control")
		el.put("value", "")
		val ctrl = el.putObject("control")
		ctrl.put("type", sheetControlToCeType(f.controlType))
		ctrl.put("conceptId", f.code)
		ctrl.putNull("value")
		// 前置文本=标题（control 内部组件，hide 时随控件隐藏）；后置单位走 postText（bridge pushUnitPostText）
		ctrl.put("preText", "${f.caption.trim().ifBlank { f.code }}：")
		f.unit?.trim()?.takeIf { it.isNotEmpty() }?.let { ctrl.put("postText", it) }
		ctrl.put("underline", true)
		ctrl.put("placeholder", "占位:${f.caption.trim().ifBlank { f.code }}")
		ctrl.putObject("extension").put("fillPlaceholder", "请输入")
		ctrl.put("disabled", true)
		when (f.controlType) {
			"Radio", "Checkbox", "MultiSelect", "Bool" -> ctrl.put("flexDirection", "row")
			else -> Unit
		}
		when (f.controlType) {
			"Text", "Number", "Memo", "Combobox", "Select", "Date", "DateTime", "Time" -> ctrl.put("minWidth", 100)
			else -> Unit
		}
		ceDateFormat(f.controlType)?.let { ctrl.put("dateFormat", it) }
		// Combobox→text：选项只供填写端快捷填，不写 CE valueSets
		if (f.options.isNotEmpty() && f.controlType != "Combobox") {
			val sets: ArrayNode = ctrl.putArray("valueSets")
			for ((value, text) in f.options) {
				val vs = sets.addObject()
				vs.put("code", value)
				vs.put("value", text.ifBlank { value })
			}
		} else if (f.controlType == "Bool") {
			val sets = ctrl.putArray("valueSets")
			val vs = sets.addObject()
			vs.put("code", "1")
			vs.put("value", f.caption.trim().ifBlank { "是" })
		}
		return el
	}

	private fun sheetControlToCeType(controlType: String): String =
		when (controlType) {
			"Text", "Number", "Memo", "Combobox" -> "text"
			"Date", "DateTime", "Time" -> "date"
			"Bool" -> "checkbox"
			"Select" -> "select"
			"MultiSelect", "Checkbox" -> "checkbox"
			"Radio" -> "radio"
			else -> "text"
		}

	private fun ceDateFormat(controlType: String): String? =
		when (controlType) {
			"Date" -> "yyyy-MM-dd"
			"DateTime" -> "yyyy-MM-dd HH:mm:ss"
			"Time" -> "HH:mm:ss"
			else -> null
		}
}
