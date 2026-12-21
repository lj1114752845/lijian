package com.ljq.nursing.modules.sheet.application.ce
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * CE 流式纸质版式：无顶栏文书名（改由文书页眉）；分组标题 + 「标签：控件」；短项同行，长项独行；无灰底表格。
 */
class SheetCeDocumentBuilderTest {
	private val mapper = ObjectMapper()

	@Test
	fun `builds flow form like ce-demo with conceptId and groups`() {
		val json = SheetCeDocumentBuilder.buildJson(
			"跌倒评估",
			listOf(
				SheetCeDocumentBuilder.Field("name", "姓名", "Text", "基础"),
				SheetCeDocumentBuilder.Field("bed", "床号", "Text", "基础"),
				SheetCeDocumentBuilder.Field(
					"gait",
					"步态",
					"Radio",
					"评估",
					listOf("n" to "正常", "w" to "虚弱"),
				),
				SheetCeDocumentBuilder.Field(
					"factors",
					"高危因素",
					"Checkbox",
					"评估",
					listOf("a" to "头晕", "b" to "用药", "c" to "视力", "d" to "如厕"),
				),
				SheetCeDocumentBuilder.Field("note", "备注", "DataSource", "其他"),
			),
		)
		val root = mapper.readTree(json)
		val main = root.path("main")
		assertTrue(main.isArray)
		assertFalse(main.any { it.path("value").asText() == "跌倒评估" })
		assertFalse(main.any { it.path("rowFlex").asText() == "center" })
		assertTrue(main.any { it.path("value").asText() == "【基础】" })
		assertTrue(main.any { it.path("value").asText() == "【评估】" })
		// 方案A：caption 收进 control.preText（随 control.hide 一起隐藏），不再独立文本节点
		assertFalse(main.any { it.path("value").asText() == "姓名：" })
		val byConcept = main.filter { it.path("type").asText() == "control" }
			.associateBy { it.path("control").path("conceptId").asText() }
		assertEquals("姓名：", byConcept["name"]!!.path("control").path("preText").asText())
		assertEquals("床号：", byConcept["bed"]!!.path("control").path("preText").asText())
		assertEquals("步态：", byConcept["gait"]!!.path("control").path("preText").asText())
		assertEquals("高危因素：", byConcept["factors"]!!.path("control").path("preText").asText())

		// 流式排版：不应生成 table
		assertFalse(main.any { it.path("type").asText() == "table" })

		val conceptIds = main.mapNotNull { el ->
			if (el.path("type").asText() == "control") {
				el.path("control").path("conceptId").asText()
			} else {
				null
			}
		}
		assertEquals(listOf("name", "bed", "gait", "factors"), conceptIds)
	}

	@Test
	fun `document carries default header with centered title and patient slots`() {
		val json = SheetCeDocumentBuilder.buildJson(
			"护士用自杀风险评估量表(NGASR)",
			listOf(SheetCeDocumentBuilder.Field("a", "甲", "Text", "表单")),
		)
		val root = mapper.readTree(json)
		val header = root.path("header")
		assertTrue(header.isArray && header.size() > 0, "版式须自带页眉（精神科等种子文书此前缺页眉）")
		val title = header[0]
		assertEquals("{{SheetName}}", title.path("value").asText())
		assertEquals(18, title.path("size").asInt())
		assertTrue(title.path("bold").asBoolean())
		assertEquals("center", title.path("rowFlex").asText())
		val joined = header.joinToString("") { it.path("value").asText() }
		for (slot in listOf("{{PatientName}}", "{{Gender}}", "{{AgeText}}", "{{WardName}}", "{{BedNo}}", "{{CureNo}}")) {
			assertTrue(joined.contains(slot), "页眉信息行须含 $slot")
		}
		// 正文不重复顶栏标题
		assertFalse(root.path("main").any { it.path("value").asText() == "{{SheetName}}" })
	}

	@Test
	fun `explicit fullRow stays on its own line`() {
		val json = SheetCeDocumentBuilder.buildJson(
			"测试",
			listOf(
				SheetCeDocumentBuilder.Field("a", "甲", "Text", "表单"),
				SheetCeDocumentBuilder.Field("b", "乙", "Text", "表单", fullRow = true),
				SheetCeDocumentBuilder.Field("c", "丙", "Text", "表单"),
			),
		)
		val main = mapper.readTree(json).path("main")
		val pre = main.filter { it.path("type").asText() == "control" }
			.associate { it.path("control").path("conceptId").asText() to it.path("control").path("preText").asText() }
		assertEquals("甲：", pre["a"])
		assertEquals("乙：", pre["b"])
		assertEquals("丙：", pre["c"])
		assertEquals(
			listOf("a", "b", "c"),
			main.mapNotNull {
				if (it.path("type").asText() == "control") it.path("control").path("conceptId").asText() else null
			},
		)
	}

	@Test
	fun `radio and checkbox always own their line`() {
		val json = SheetCeDocumentBuilder.buildJson(
			"测试",
			listOf(
				SheetCeDocumentBuilder.Field("d", "日期", "Date", "表单"),
				SheetCeDocumentBuilder.Field(
					"yn",
					"是否",
					"Radio",
					"表单",
					listOf("Y" to "是", "N" to "否"),
				),
				SheetCeDocumentBuilder.Field("t", "体温", "Text", "表单"),
			),
		)
		val main = mapper.readTree(json).path("main")
		val conceptIds = main.mapNotNull {
			if (it.path("type").asText() == "control") it.path("control").path("conceptId").asText() else null
		}
		assertEquals(listOf("d", "yn", "t"), conceptIds)
		// caption 进 preText 后按 control 序断言；独行的是否前后仍有换行
		val pre = main.filter { it.path("type").asText() == "control" }
			.associate { it.path("control").path("conceptId").asText() to it.path("control").path("preText").asText() }
		assertEquals("日期：", pre["d"])
		assertEquals("是否：", pre["yn"])
		assertEquals("体温：", pre["t"])
		val values = main.map { it.path("value").asText() }
		val dIdx = main.indexOfFirst { it.path("control").path("conceptId").asText() == "d" }
		val ynIdx = main.indexOfFirst { it.path("control").path("conceptId").asText() == "yn" }
		val tIdx = main.indexOfFirst { it.path("control").path("conceptId").asText() == "t" }
		assertTrue(values.subList(dIdx, ynIdx).any { it == "\n" })
		assertTrue(values.subList(ynIdx, tIdx).any { it == "\n" })
	}

	@Test
	fun `Number fields bind into CE as text controls`() {
		val json = SheetCeDocumentBuilder.buildJson(
			"一般护理记录单",
			listOf(
				SheetCeDocumentBuilder.Field("RESP_RATE", "呼吸", "Number", "生命体征"),
				SheetCeDocumentBuilder.Field("BP_SYS", "高压", "Number", "生命体征"),
			),
		)
		val main = mapper.readTree(json).path("main")
		val controls = main.filter { it.path("type").asText() == "control" }
		assertEquals(2, controls.size)
		assertTrue(controls.all { it.path("control").path("type").asText() == "text" })
		assertEquals("RESP_RATE", controls[0].path("control").path("conceptId").asText())
	}

	@Test
	fun `scale items each get own line with label prefix`() {
		val scored = (1..4).map { i ->
			SheetCeDocumentBuilder.Field(
				"s$i",
				"条目$i",
				"Radio",
				"量表",
				listOf("0" to "0分", "1" to "1分", "2" to "2分", "3" to "3分"),
			)
		}
		val json = SheetCeDocumentBuilder.buildJson("量表", scored)
		val main = mapper.readTree(json).path("main")
		assertFalse(main.any { it.path("type").asText() == "table" })
		val pre = main.filter { it.path("type").asText() == "control" }
			.associate { it.path("control").path("conceptId").asText() to it.path("control").path("preText").asText() }
		assertEquals("条目1：", pre["s1"])
		assertEquals("条目4：", pre["s4"])
		assertEquals(
			listOf("s1", "s2", "s3", "s4"),
			main.mapNotNull {
				if (it.path("type").asText() == "control") it.path("control").path("conceptId").asText() else null
			},
		)
	}
}
