package com.ljq.nursing.modules.vital.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.sheet.application.extract.SheetExtractService
import com.ljq.nursing.modules.sheetassessment.infra.SheetAssessmentJdbcRepository
import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class IoSheetPullServiceTest {

	@Mock lateinit var sheets: SheetAssessmentJdbcRepository
	@Mock lateinit var sysConfig: SysConfigService
	@Mock lateinit var sheetExtract: SheetExtractService

	lateinit var service: IoSheetPullService

	private val zone = ZoneId.of("Asia/Shanghai")

	@BeforeEach
	fun setUp() {
		whenever(sheetExtract.expressionOrNull(any())).thenReturn("{}")
		whenever(sheetExtract.extractIoLine(any())).thenAnswer { inv ->
			@Suppress("UNCHECKED_CAST")
			val ctx = inv.getArgument<Map<String, Any?>>(0)
			val item = (ctx["Item"] as? Map<String, Map<String, Any?>>).orEmpty()
			fun g(code: String): String? =
				item[code]?.get("Value")?.toString()?.trim()?.ifBlank { null }
			mapOf(
				"recTime" to g("REC_TIME"),
				"totalIn" to g("TOTAL_IN"),
				"totalOut" to g("TOTAL_OUT"),
				"urine" to g("URINE_ML"),
				"stool" to g("STOOL"),
				"drainage" to g("DRAINAGE_ML"),
			)
		}
		service = IoSheetPullService(sheets, sysConfig, sheetExtract)
		whenever(sysConfig.getString(eq(SysConfigGroups.VITAL), any(), any())).thenAnswer { inv ->
			inv.getArgument<String>(2)
		}
	}

	private fun stubWindow(from: Instant, to: Instant, rows: List<SheetAssessmentJdbcRepository.RecordRow>) {
		whenever(
			sheets.findByCureNoBizTimeWindow(
				eq("C1"),
				eq("IO_RECORD"),
				eq(from),
				eq(to),
				eq("REC_TIME"),
				org.mockito.kotlin.isNull(),
			),
		).thenReturn(rows)
	}

	@Test
	fun `lists only rows with totals urine or stool and skips detail`() {
		val day = LocalDate.parse("2026-10-06")
		val from = day.atStartOfDay(zone).toInstant()
		val to = day.plusDays(1).atStartOfDay(zone).toInstant()
		val t1 = Instant.parse("2026-10-06T02:00:00Z")
		val t2 = Instant.parse("2026-10-06T08:00:00Z")
		stubWindow(from, to, listOf(rec("A", t1), rec("B", t2, submit = t2)))
		whenever(sheets.findDetailsForRecords(any())).thenReturn(
			listOf(
				cell("A", "IN_AMT", "500"),
				cell("A", "OUT_AMT", "200"),
				cell("B", "TOTAL_IN", "2100"),
				cell("B", "TOTAL_OUT", "1800"),
				cell("B", "URINE_ML", "1500"),
				cell("B", "STOOL", "E/1", "E/1"),
				cell("B", "DRAINAGE_ML", "80"),
			),
		)
		val list = service.listInRange("C1", from, to)
		assertEquals(1, list.lines.size)
		assertEquals("B", list.lines[0].recordId)
		assertEquals(0, BigDecimal("2100").compareTo(list.lines[0].intakeMl))
		assertEquals(0, BigDecimal("1800").compareTo(list.lines[0].outputMl))
		assertEquals(0, BigDecimal("1500").compareTo(list.lines[0].urineMl))
		assertEquals("E/1", list.lines[0].stool)
		assertEquals(0, BigDecimal("80").compareTo(list.lines[0].drainageMl))
	}

	@Test
	fun `day summary sums listed rows`() {
		val day = LocalDate.parse("2026-10-06")
		val from = day.atStartOfDay(zone).toInstant()
		val to = day.plusDays(1).atStartOfDay(zone).toInstant()
		val t = Instant.parse("2026-10-06T02:00:00Z")
		stubWindow(from, to, listOf(rec("A", t), rec("B", t)))
		whenever(sheets.findDetailsForRecords(any())).thenReturn(
			listOf(
				cell("A", "IN_AMT", "100"),
				cell("B", "TOTAL_IN", "999"),
				cell("B", "TOTAL_OUT", "888"),
				cell("B", "STOOL", "1"),
			),
		)
		val vo = service.preview("C1", day)
		assertEquals(IoSheetPullService.SOURCE_LIST, vo.source)
		assertEquals(0, BigDecimal("999").compareTo(vo.intakeMl))
		assertEquals(0, BigDecimal("888").compareTo(vo.outputMl))
		assertEquals("1", vo.stool)
		assertNull(vo.urineVolumeMl)
	}

	@Test
	fun `line bizTime uses item datetime not submit`() {
		val day = LocalDate.parse("2026-10-06")
		val from = day.atStartOfDay(zone).toInstant()
		val to = day.plusDays(1).atStartOfDay(zone).toInstant()
		val submit = Instant.parse("2026-10-08T00:00:00Z")
		stubWindow(from, to, listOf(rec("B", submit, submit = submit)))
		whenever(sheets.findDetailsForRecords(any())).thenReturn(
			listOf(
				cell("B", "REC_TIME", "2026-10-06 16:00"),
				cell("B", "TOTAL_IN", "100"),
			),
		)
		val list = service.listInRange("C1", from, to)
		val expected = java.time.LocalDateTime.parse("2026-10-06T16:00").atZone(zone).toInstant()
		assertEquals(expected, list.lines[0].bizTime)
	}

	@Test
	fun `line bizTime falls back to submit when no item date`() {
		val day = LocalDate.parse("2026-10-06")
		val from = day.atStartOfDay(zone).toInstant()
		val to = day.plusDays(1).atStartOfDay(zone).toInstant()
		val submit = Instant.parse("2026-10-06T08:00:00Z")
		stubWindow(from, to, listOf(rec("B", submit, submit = submit)))
		whenever(sheets.findDetailsForRecords(any())).thenReturn(
			listOf(cell("B", "TOTAL_OUT", "40")),
		)
		val list = service.listInRange("C1", from, to)
		assertEquals(submit, list.lines[0].bizTime)
	}

	@Test
	fun `rejects when EXTRACT IO_LINE missing`() {
		whenever(sheetExtract.expressionOrNull(any())).thenReturn(null)
		val day = LocalDate.parse("2026-10-06")
		val from = day.atStartOfDay(zone).toInstant()
		val to = day.plusDays(1).atStartOfDay(zone).toInstant()
		val ex = assertThrows(BizException::class.java) {
			service.listInRange("C1", from, to)
		}
		assertTrue(ex.message!!.contains("EXTRACT.IO_LINE"))
	}

	@Test
	fun `rejects empty sheet code config`() {
		whenever(sysConfig.getString(eq(SysConfigGroups.VITAL), eq(SysConfigKeys.IO_SHEET_CODE), any())).thenReturn("  ")
		val day = LocalDate.parse("2026-10-06")
		val ex = assertThrows(BizException::class.java) {
			service.preview("C1", day)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains(SysConfigKeys.IO_SHEET_CODE))
	}

	private fun rec(id: String, at: Instant, submit: Instant? = null) = SheetAssessmentJdbcRepository.RecordRow(
		id = id, sheetCode = "IO_RECORD", patientId = "P1", visitId = "1",
		cureNo = "C1", recordTime = at, submitTime = submit, score = BigDecimal.ZERO, status = if (submit != null) 2 else 1,
		signerId = null, signerName = null, signTime = null, detailsJson = null,
		createTime = at, createBy = "N1", createName = "赵", updateTime = null, updateBy = null, updateName = null,
	)

	private fun cell(recordId: String, fieldCode: String, value: String, text: String = value) =
		SheetAssessmentJdbcRepository.DetailRow(
			recordId = recordId,
			fieldCode = fieldCode,
			mappingCode = null,
			value = value,
			text = text,
			additionalText = null,
			score = BigDecimal.ZERO,
		)
}
