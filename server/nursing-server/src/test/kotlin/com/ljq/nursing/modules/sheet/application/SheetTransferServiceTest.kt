package com.ljq.nursing.modules.sheet.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
import com.ljq.nursing.modules.sheet.api.dto.SheetExportRequest
import com.ljq.nursing.modules.sheet.api.dto.SheetTransferPackage
import com.ljq.nursing.modules.sheet.api.dto.SheetTransferSheet
import com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository
import com.ljq.nursing.modules.sheet.infra.SheetUsageJdbcRepository
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.quality.Strictness
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.SimpleTransactionStatus
import java.time.Instant

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SheetTransferServiceTest {

	@Mock
	lateinit var sheets: SheetJdbcRepository

	@Mock
	lateinit var metadata: MetadataJdbcRepository

	@Mock
	lateinit var usage: SheetUsageJdbcRepository

	@Mock
	lateinit var transactionManager: PlatformTransactionManager

	lateinit var sheetService: SheetService
	lateinit var transfer: SheetTransferService

	@BeforeEach
	fun setUp() {
		whenever(transactionManager.getTransaction(any())).thenReturn(SimpleTransactionStatus())
		sheetService = SheetService(sheets, metadata, ObjectMapper(), usage)
		transfer = SheetTransferService(sheetService, sheets, ObjectMapper(), transactionManager)
		whenever(metadata.findEnabled(eq("SHEET_CATEGORY"))).thenReturn(
			listOf(
				MetadataJdbcRepository.MetadataRow(
					id = 1L,
					enabled = 1,
					category = "SHEET_CATEGORY",
					code = "ASSESS",
					name = "综合评估",
					unit = null,
					sortOrder = 10,
					reserved1 = null,
					reserved2 = null,
					remark = null,
					createTime = Instant.parse("2026-01-01T00:00:00Z"),
					createBy = "SYSTEM",
					createName = "系统",
					updateTime = null,
					updateBy = null,
					updateName = null,
				),
			),
		)
	}

	@Test
	fun `import skips existing sheet code`() {
		whenever(sheets.codeExists("ADM")).thenReturn(true)

		val result = transfer.importTemplates(
			SheetTransferPackage(
				sheets = listOf(
					SheetTransferSheet(code = "ADM", name = "入院评估", category = "ASSESS"),
				),
			),
			admin(),
		)

		assertTrue(result.imported.isEmpty())
		assertEquals(1, result.skipped.size)
		assertEquals("ADM", result.skipped[0].code)
		verify(sheets, never()).insertSheet(
			any<String>(), any<String>(), anyOrNull(), any<Int>(), any<Int>(),
			anyOrNull(), any<Int>(), any<Int>(), anyOrNull(), any<AuditActor>(),
		)
		verify(sheets, never()).deleteSheet(any())
	}

	@Test
	fun `import maps create conflict to skip without delete`() {
		whenever(sheets.codeExists("RACE")).thenReturn(false)
		doThrow(BizException.conflict("文书编码已存在"))
			.whenever(sheets)
			.insertSheet(
				any<String>(), any<String>(), anyOrNull(), any<Int>(), any<Int>(),
				anyOrNull(), any<Int>(), any<Int>(), anyOrNull(), any<AuditActor>(),
			)

		val result = transfer.importTemplates(
			SheetTransferPackage(
				sheets = listOf(
					SheetTransferSheet(code = "RACE", name = "竞态文书", category = "ASSESS"),
				),
			),
			admin(),
		)

		assertTrue(result.imported.isEmpty())
		assertTrue(result.failed.isEmpty())
		assertEquals(1, result.skipped.size)
		assertEquals("RACE", result.skipped[0].code)
		verify(sheets, never()).deleteSheet(any())
	}

	@Test
	fun `import creates new sheet`() {
		whenever(sheets.codeExists("NEW_SHEET")).thenReturn(false)

		val result = transfer.importTemplates(
			SheetTransferPackage(
				sheets = listOf(
					SheetTransferSheet(code = "NEW_SHEET", name = "新文书", category = "ASSESS"),
				),
			),
			admin(),
		)

		assertEquals(listOf("NEW_SHEET"), result.imported)
		assertTrue(result.skipped.isEmpty())
		assertTrue(result.failed.isEmpty())
		verify(sheets).insertSheet(
			eq("NEW_SHEET"),
			eq("新文书"),
			eq("ASSESS"),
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
	fun `export rejects empty codes`() {
		val ex = org.junit.jupiter.api.Assertions.assertThrows(BizException::class.java) {
			transfer.exportTemplates(SheetExportRequest(codes = emptyList()))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}


	@Test
	fun `import item failure rolls back without manual delete compensation`() {
		whenever(sheets.codeExists("HALF")).thenReturn(false)
		whenever(sheets.findSheet("HALF")).thenReturn(
			SheetJdbcRepository.SheetRow(
				code = "HALF", name = "半成品", category = "ASSESS", enabled = 1, sortOrder = 0,
				tags = null, extProperties = null,
				createTime = Instant.parse("2026-01-01T00:00:00Z"), createBy = "Admin", createName = "超管",
				updateTime = null, updateBy = null, updateName = null,
			),
		)
		whenever(sheets.countRecords("HALF")).thenReturn(0L)
		doThrow(RuntimeException("item insert failed"))
			.whenever(sheets).insertItem(any(), any())

		val result = transfer.importTemplates(
			SheetTransferPackage(
				sheets = listOf(
					SheetTransferSheet(
						code = "HALF", name = "半成品", category = "ASSESS",
						items = listOf(
							com.ljq.nursing.modules.sheet.api.dto.SheetTransferItem(
								code = "f1", caption = "字段1", controlType = "Text",
							),
						),
					),
				),
			),
			admin(),
		)

		assertTrue(result.imported.isEmpty())
		assertEquals(1, result.failed.size)
		assertEquals("HALF", result.failed[0].code)
		verify(sheets, never()).deleteSheet(any())
	}

	private fun admin() = LoginUser(
		id = 1,
		empNo = "Admin",
		name = "超管",
		reserved = true,
		roles = listOf("ADMIN"),
		permissions = emptyList(),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)
}
