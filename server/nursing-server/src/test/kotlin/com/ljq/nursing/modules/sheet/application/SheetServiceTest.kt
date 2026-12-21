package com.ljq.nursing.modules.sheet.application

import com.ljq.nursing.common.api.PageQuery
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
import com.ljq.nursing.modules.sheet.api.dto.CreateSheetRequest
import com.ljq.nursing.modules.sheet.api.dto.UpsertSheetItemRequest
import com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository
import com.ljq.nursing.modules.sheet.infra.SheetUsageJdbcRepository
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.quality.Strictness
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.Instant

/**
 * SheetService：文书创建/字段控件校验。测业务函数，不发 HTTP。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SheetServiceTest {

	@Mock
	lateinit var sheets: SheetJdbcRepository

	@Mock
	lateinit var metadata: MetadataJdbcRepository

	@Mock
	lateinit var usage: SheetUsageJdbcRepository

	lateinit var service: SheetService

	@BeforeEach
	fun setUp() {
		service = SheetService(sheets, metadata, ObjectMapper(), usage)
		whenever(metadata.findEnabled(any())).thenReturn(emptyList())
	}

	@Test
	fun `listFrequent orders by count then recent and respects limit`() {
		whenever(metadata.findEnabled(eq("SHEET_CATEGORY"))).thenReturn(
			listOf(metaRow("ASSESS", "综合评估")),
		)
		whenever(sheets.findLookupEnabled()).thenReturn(
			listOf(
				sheetRow("A").copy(name = "甲", category = "ASSESS"),
				sheetRow("B").copy(name = "乙", category = "ASSESS"),
				sheetRow("C").copy(name = "丙", category = "ASSESS"),
			),
		)
		val t1 = Instant.parse("2026-03-01T00:00:00Z")
		val t2 = Instant.parse("2026-03-02T00:00:00Z")
		// repo 已按 use_count DESC, last_used_at DESC
		whenever(usage.listTopByUser(eq("N01"), eq(6))).thenReturn(
			listOf(
				SheetUsageJdbcRepository.UsageRow("N01", "B", 5, t2),
				SheetUsageJdbcRepository.UsageRow("N01", "A", 5, t1),
				SheetUsageJdbcRepository.UsageRow("N01", "C", 1, t2),
			),
		)

		val rows = service.listFrequent(nurse("N01"), limit = 2)

		assertEquals(listOf("B", "A"), rows.map { it.code })
		assertEquals(5, rows[0].useCount)
		assertEquals(5, rows[1].useCount)
	}

	@Test
	fun `listFrequent skips disabled and assess hidden sheets`() {
		whenever(sheets.findLookupEnabled()).thenReturn(
			listOf(
				sheetRow("OK").copy(name = "可见", category = "ASSESS"),
				sheetRow("HIDE").copy(name = "评估隐藏", category = "HIDDEN", assessHidden = 1),
			),
		)
		whenever(usage.listTopByUser(eq("N01"), eq(24))).thenReturn(
			listOf(
				SheetUsageJdbcRepository.UsageRow("N01", "GONE", 9, Instant.parse("2026-03-01T00:00:00Z")),
				SheetUsageJdbcRepository.UsageRow("N01", "HIDE", 8, Instant.parse("2026-03-01T00:00:00Z")),
				SheetUsageJdbcRepository.UsageRow("N01", "OK", 1, Instant.parse("2026-03-01T00:00:00Z")),
			),
		)

		val rows = service.listFrequent(nurse("N01"), limit = 8)

		assertEquals(listOf("OK"), rows.map { it.code })
		assertEquals(1, rows.single().useCount)
	}

	@Test
	fun `listLookup RECORD keeps only record visible sheets`() {
		whenever(sheets.findLookupEnabled()).thenReturn(
			listOf(
				sheetRow("NURSE_RECORD").copy(recordVisible = 1),
				sheetRow("ASSESS_PAIN"),
			),
		)

		val rows = service.listLookup("RECORD")

		assertEquals(listOf("NURSE_RECORD"), rows.map { it.code })
	}

	@Test
	fun `listLookup ASSESS excludes assess hidden sheets`() {
		whenever(sheets.findLookupEnabled()).thenReturn(
			listOf(
				sheetRow("ASSESS_PAIN"),
				sheetRow("IO_RECORD").copy(recordVisible = 1, assessHidden = 1),
			),
		)

		val rows = service.listLookup("ASSESS")

		assertEquals(listOf("ASSESS_PAIN"), rows.map { it.code })
	}

	@Test
	fun `listFrequent empty empNo returns empty`() {
		val rows = service.listFrequent(nurse("  "), limit = 8)
		assertTrue(rows.isEmpty())
		verify(usage, never()).listTopByUser(any(), any())
	}

	@Test
	fun `bumpUsage delegates to repository`() {
		service.bumpUsage("N01", "ADM")
		verify(usage).bump("N01", "ADM")
	}

	@Test
	fun `create rejects duplicate sheet code`() {
		whenever(sheets.codeExists("ADM")).thenReturn(true)
		whenever(metadata.findEnabled(eq("SHEET_CATEGORY"))).thenReturn(
			listOf(metaRow("ASSESS", "综合评估")),
		)

		val ex = assertThrows(BizException::class.java) {
			service.create(
				CreateSheetRequest(code = "ADM", name = "入院评估", category = "ASSESS"),
				admin(),
			)
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		verify(sheets, never()).insertSheet(
			any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
		)
	}

	@Test
	fun `create rejects blank category`() {
		whenever(sheets.codeExists("NURSE_NOTE")).thenReturn(false)

		val ex = assertThrows(BizException::class.java) {
			service.create(CreateSheetRequest(code = "NURSE_NOTE", name = "护理记录"), admin())
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(sheets, never()).insertSheet(
			any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
		)
	}

	@Test
	fun `create rejects invalid visibility flag`() {
		whenever(sheets.codeExists("NURSE_NOTE")).thenReturn(false)
		whenever(metadata.findEnabled(eq("SHEET_CATEGORY"))).thenReturn(
			listOf(metaRow("ASSESS", "综合评估")),
		)

		val ex = assertThrows(BizException::class.java) {
			service.create(
				CreateSheetRequest(
					code = "NURSE_NOTE",
					name = "护理记录",
					category = "ASSESS",
					assessHidden = 2,
				),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(sheets, never()).insertSheet(
			any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
		)
	}

	@Test
	fun `create succeeds`() {
		whenever(sheets.codeExists("NURSE_NOTE")).thenReturn(false)
		whenever(metadata.findEnabled(eq("SHEET_CATEGORY"))).thenReturn(
			listOf(metaRow("RECORD", "护理记录")),
		)

		service.create(
			CreateSheetRequest(code = "NURSE_NOTE", name = "护理记录", category = "RECORD"),
			admin(),
		)

		verify(sheets).insertSheet(
			eq("NURSE_NOTE"),
			eq("护理记录"),
			eq("RECORD"),
			eq(1),
			eq(0),
			eq(null),
			eq(0),
			eq(0),
			eq(null),
			any(),
		)
	}

	@Test
	fun `listSummaries empty when no codes`() {
		whenever(sheets.countSheets(null, null)).thenReturn(0L)
		val page = service.listSummaries(category = null, q = null, pageQuery = PageQuery.of(1, 20))
		assertTrue(page.list.isEmpty())
		assertEquals(0L, page.total)
	}

	@Test
	fun `listSummaries pages by pageQuery`() {
		whenever(sheets.countSheets(null, null)).thenReturn(25L)
		whenever(sheets.findSheetCodes(null, null, 0, 20)).thenReturn(listOf("A", "B"))
		whenever(sheets.findSheetsByCodes(listOf("A", "B"))).thenReturn(
			listOf(sheetRow("A"), sheetRow("B")),
		)

		val page = service.listSummaries(category = null, q = null, pageQuery = PageQuery.of(1, 20))

		assertEquals(2, page.list.size)
		assertEquals(25L, page.total)
		assertEquals(1, page.page)
		assertEquals(20, page.pageSize)
		verify(sheets).findSheetCodes(null, null, 0, 20)
	}

	@Test
	fun `listSummaries passes category and keyword filters`() {
		whenever(sheets.countSheets(eq("HIDDEN"), eq("出入"))).thenReturn(1L)
		whenever(sheets.findSheetCodes(eq("HIDDEN"), eq("出入"), eq(0), eq(20)))
			.thenReturn(listOf("IO_ITEM_RECORD_CHILD"))
		whenever(sheets.findSheetsByCodes(listOf("IO_ITEM_RECORD_CHILD"))).thenReturn(
			listOf(sheetRow("IO_ITEM_RECORD_CHILD")),
		)

		val page = service.listSummaries(
			category = "HIDDEN",
			q = "出入",
			pageQuery = PageQuery.of(1, 20),
		)

		assertEquals(1, page.list.size)
		assertEquals("IO_ITEM_RECORD_CHILD", page.list[0].code)
		verify(sheets).countSheets("HIDDEN", "出入")
		verify(sheets).findSheetCodes("HIDDEN", "出入", 0, 20)
	}

	@Test
	fun `updateStatus rejects invalid enabled`() {
		val ex = assertThrows(BizException::class.java) {
			service.updateStatus("ADM", 3, admin())
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `createItem rejects unknown controlType`() {
		whenever(sheets.findSheet("ADM")).thenReturn(sheetRow("ADM"))
		whenever(sheets.findItem("ADM", "f1")).thenReturn(null)

		val ex = assertThrows(BizException::class.java) {
			service.createItem(
				"ADM",
				UpsertSheetItemRequest(code = "f1", caption = "字段1", controlType = "NotExist"),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("控件类型"))
		verify(sheets, never()).insertItem(any(), any())
	}

	@Test
	fun `createItem succeeds for Text`() {
		whenever(sheets.findSheet("ADM")).thenReturn(sheetRow("ADM"))
		whenever(sheets.findItem("ADM", "name")).thenReturn(null)

		service.createItem(
			"ADM",
			UpsertSheetItemRequest(code = "name", caption = "姓名", controlType = "Text"),
			admin(),
		)
		verify(sheets).insertItem(any(), any())
	}

	@Test
	fun `createItem succeeds for Number`() {
		whenever(sheets.findSheet("ADM")).thenReturn(sheetRow("ADM"))
		whenever(sheets.findItem("ADM", "resp")).thenReturn(null)

		service.createItem(
			"ADM",
			UpsertSheetItemRequest(code = "resp", caption = "呼吸", controlType = "Number"),
			admin(),
		)
		verify(sheets).insertItem(any(), any())
	}

	@Test
	fun `createItem succeeds for Combobox`() {
		whenever(sheets.findSheet("ADM")).thenReturn(sheetRow("ADM"))
		whenever(sheets.findItem("ADM", "allergy")).thenReturn(null)

		service.createItem(
			"ADM",
			UpsertSheetItemRequest(
				code = "allergy",
				caption = "过敏史",
				controlType = "Combobox",
				extProperties = """{"ComboboxPickMode":"append"}""",
			),
			admin(),
		)
		verify(sheets).insertItem(any(), any())
	}

	@Test
	fun `createItem rejects duplicate item code`() {
		whenever(sheets.findSheet("ADM")).thenReturn(sheetRow("ADM"))
		whenever(sheets.findItem("ADM", "name")).thenReturn(
			SheetJdbcRepository.ItemRow(
				sheetCode = "ADM",
				code = "name",
				caption = "姓名",
				controlType = "Text",
				sortOrder = 0,
				groupName = null,
				mappingCode = null,
				optionSourceScript = null,
				preloadScript = null,
				triggerFields = null,
				uiExpr = null,
				dataExpr = null,
				onClickScript = null,
				extProperties = null,
			),
		)

		val ex = assertThrows(BizException::class.java) {
			service.createItem(
				"ADM",
				UpsertSheetItemRequest(code = "name", caption = "姓名", controlType = "Text"),
				admin(),
			)
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
	}

	@Test
	fun `delete rejects when has records`() {
		whenever(sheets.findSheet("ADM")).thenReturn(sheetRow("ADM"))
		whenever(sheets.countRecords("ADM")).thenReturn(3)

		val ex = assertThrows(BizException::class.java) {
			service.delete("ADM")
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		verify(sheets, never()).deleteSheet(any())
	}

	@Test
	fun `getEnabledConfig rejects blank code`() {
		val ex = assertThrows(BizException::class.java) {
			service.getEnabledConfig("  ")
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `getEnabledConfig rejects when no enabled sheet`() {
		whenever(sheets.findLookupEnabled()).thenReturn(emptyList())
		val ex = assertThrows(BizException::class.java) {
			service.getEnabledConfig("RISK_FALL")
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `getEnabledConfig returns enabled config`() {
		whenever(sheets.findLookupEnabled()).thenReturn(listOf(sheetRow("RISK_FALL")))
		whenever(sheets.findSheet("RISK_FALL")).thenReturn(sheetRow("RISK_FALL"))
		whenever(sheets.findAllOptions("RISK_FALL")).thenReturn(emptyList())
		whenever(sheets.findItems("RISK_FALL")).thenReturn(emptyList())

		val cfg = service.getEnabledConfig("RISK_FALL")

		assertEquals("RISK_FALL", cfg.code)
		assertEquals("测试文书", cfg.name)
		@Suppress("UNCHECKED_CAST")
		val doc = cfg.ceDocument as Map<String, Any?>
		assertTrue(doc.containsKey("main"))
	}

	@Test
	fun `getConfig parses ceDocument json array`() {
		whenever(sheets.findSheet("ADM")).thenReturn(
			sheetRow("ADM").copy(ceDocument = """{"main":[{"value":"标题"}]}"""),
		)
		whenever(sheets.findAllOptions("ADM")).thenReturn(emptyList())
		whenever(sheets.findItems("ADM")).thenReturn(emptyList())

		val cfg = service.getConfig("ADM")

		@Suppress("UNCHECKED_CAST")
		val doc = cfg.ceDocument as Map<String, Any?>
		@Suppress("UNCHECKED_CAST")
		val main = doc["main"] as List<*>
		assertEquals(1, main.size)
	}

	@Test
	fun `updateCeDocument persists json`() {
		whenever(sheets.findSheet("ADM")).thenReturn(sheetRow("ADM"))
		val raw = """{"main":[{"value":"x"}]}"""

		service.updateCeDocument(
			"ADM",
			com.ljq.nursing.modules.sheet.api.dto.UpdateSheetCeDocumentRequest(ceDocument = raw),
			admin(),
		)

		verify(sheets).updateCeDocument(eq("ADM"), eq(raw), any())
	}

	@Test
	fun `updateCeDocument rejects invalid json`() {
		whenever(sheets.findSheet("ADM")).thenReturn(sheetRow("ADM"))

		val ex = assertThrows(BizException::class.java) {
			service.updateCeDocument(
				"ADM",
				com.ljq.nursing.modules.sheet.api.dto.UpdateSheetCeDocumentRequest(ceDocument = "{bad"),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(sheets, never()).updateCeDocument(any(), any(), any())
	}

	private fun admin() = nurse("Admin").copy(name = "超管", reserved = true, roles = listOf("ADMIN"))

	private fun nurse(empNo: String) = LoginUser(
		id = 1,
		empNo = empNo,
		name = "护士",
		reserved = false,
		roles = listOf("NURSE"),
		permissions = emptyList(),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)

	private fun sheetRow(code: String) = SheetJdbcRepository.SheetRow(
		code = code,
		name = "测试文书",
		category = null,
		enabled = 1,
		sortOrder = 0,
		tags = null,
		extProperties = null,
		createTime = Instant.parse("2026-01-01T00:00:00Z"),
		createBy = "Admin",
		createName = "超管",
		updateTime = null,
		updateBy = null,
		updateName = null,
	)

	private fun metaRow(code: String, name: String, reserved1: String? = null) = MetadataJdbcRepository.MetadataRow(
		id = 1L,
		enabled = 1,
		category = "SHEET_CATEGORY",
		code = code,
		name = name,
		unit = null,
		sortOrder = 10,
		reserved1 = reserved1,
		reserved2 = null,
		remark = null,
		createTime = Instant.parse("2026-01-01T00:00:00Z"),
		createBy = "SYSTEM",
		createName = "系统",
		updateTime = null,
		updateBy = null,
		updateName = null,
	)
}
