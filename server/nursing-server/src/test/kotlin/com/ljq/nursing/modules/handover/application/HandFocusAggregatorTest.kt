package com.ljq.nursing.modules.handover.application

import com.ljq.nursing.modules.handover.api.dto.HandFocusItemVo
import com.ljq.nursing.modules.handover.infra.HandFocusJdbcRepository
import com.ljq.nursing.modules.handover.infra.HandJdbcRepository
import com.ljq.nursing.modules.qc.infra.AdverseEventJdbcRepository
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HandFocusAggregatorTest {

	@Mock
	lateinit var focusRepo: HandFocusJdbcRepository

	@Mock
	lateinit var hands: HandJdbcRepository

	@Mock
	lateinit var adverseEvents: AdverseEventJdbcRepository

	lateinit var aggregator: HandFocusAggregator

	private val date = LocalDate.of(2026, 11, 9)

	@BeforeEach
	fun setUp() {
		aggregator = HandFocusAggregator(focusRepo, hands, adverseEvents)
		whenever(focusRepo.findVisitEvents(any(), any(), any())).thenReturn(emptyList())
		whenever(focusRepo.findSurgeries(any(), any(), any())).thenReturn(emptyList())
		whenever(focusRepo.findCriticalTasks(any(), any(), any())).thenReturn(emptyList())
		whenever(adverseEvents.findFocusEvents(any(), any(), any())).thenReturn(emptyList())
		whenever(focusRepo.findRiskChanges(any(), any(), any())).thenReturn(emptyList())
		whenever(focusRepo.findVitalRecords(any(), any(), any())).thenReturn(emptyList())
		whenever(focusRepo.findPendingOrders(any(), any())).thenReturn(emptyList())
		whenever(focusRepo.findOverdueTasks(any(), any(), any())).thenReturn(emptyList())
		whenever(focusRepo.findIoDays(any(), any())).thenReturn(emptyList())
	}

	@Test
	fun `windowOf cross midnight adds one day`() {
		val w = aggregator.windowOf(date, "22:00", "08:00")
		assertEquals(LocalDateTime.of(2026, 11, 9, 22, 0), w.start)
		assertEquals(LocalDateTime.of(2026, 11, 10, 8, 0), w.end)
	}

	@Test
	fun `windowOf equal clocks means full day`() {
		val w = aggregator.windowOf(date, "08:00", "08:00")
		assertEquals(LocalDateTime.of(2026, 11, 10, 8, 0), w.end)
	}

	@Test
	fun `windowOfShift prefers stored snapshot`() {
		val shift = shiftRow(
			ext = """{"windowStart":"2026-11-09T07:30","windowEnd":"2026-11-09T15:30"}""",
		)
		val w = aggregator.windowOfShift(shift, "08:00", "16:00")
		assertEquals(LocalDateTime.of(2026, 11, 9, 7, 30), w.start)
		assertEquals(HandFocusAggregator.SOURCE_SNAPSHOT, w.source)
	}

	@Test
	fun `windowOfShift falls back to template when snapshot missing`() {
		val w = aggregator.windowOfShift(shiftRow(ext = null), "08:00", "16:00")
		assertEquals(LocalDateTime.of(2026, 11, 9, 8, 0), w.start)
		assertEquals(HandFocusAggregator.SOURCE_DERIVED, w.source)
	}

	@Test
	fun `aggregate caps per kind and sorts by priority`() {
		val admits = (1..25).map { i -> row("ADMIT", LocalDateTime.of(2026, 11, 9, 9, i % 60), "新入院") }
		val criticals = (1..3).map { i -> row("CRITICAL", LocalDateTime.of(2026, 11, 9, 14, i), "危急值") }
		whenever(focusRepo.findVisitEvents(any(), any(), any())).thenReturn(admits)
		whenever(focusRepo.findCriticalTasks(any(), any(), any())).thenReturn(criticals)

		val w = aggregator.windowOf(date, "08:00", "16:00")
		val result = aggregator.aggregate(listOf("NK1W"), w)

		assertEquals(23, result.items.size)
		assertEquals(20, result.items.count { it.kind == "ADMIT" })
		assertEquals(listOf("CRITICAL", "CRITICAL", "CRITICAL"), result.items.take(3).map { it.kind })
	}

	@Test
	fun `aggregate builds abnormal vital and negative io items`() {
		whenever(focusRepo.findVitalRecords(any(), any(), any())).thenReturn(
			listOf(
				HandFocusJdbcRepository.VitalRow(
					recordId = "V1",
					cureNo = "C1",
					visitId = 1,
					bedNo = "01",
					patientName = "张三",
					recordTime = LocalDateTime.of(2026, 11, 9, 10, 0),
					tempValue = BigDecimal("39.2"),
					pulseValue = BigDecimal("80"),
				),
			),
		)
		whenever(focusRepo.findIoDays(any(), any())).thenReturn(
			listOf(
				HandFocusJdbcRepository.IoRow(
					recordId = "D1",
					cureNo = "C1",
					visitId = 1,
					bedNo = "01",
					patientName = "张三",
					recordTime = LocalDateTime.of(2026, 11, 9, 0, 0),
					intakeValue = BigDecimal("500"),
					outputValue = BigDecimal("900"),
				),
			),
		)

		val result = aggregator.aggregate(listOf("NK1W"), aggregator.windowOf(date, "08:00", "16:00"))

		val vital = result.items.filter { it.kind == "VITAL" }
		assertEquals(1, vital.size)
		assertTrue(vital[0].detail.contains("39.2"))
		val io = result.items.filter { it.kind == "IO_NEGATIVE" }
		assertEquals(1, io.size)
		assertTrue(io[0].detail.contains("500"))
	}

	@Test
	fun `aggregate queries io by shift business date`() {
		aggregator.aggregate(listOf("NK1W"), aggregator.windowOf(date, "22:00", "08:00"))

		verify(focusRepo).findIoDays(eq(listOf("NK1W")), eq(date))
	}

	@Test
	fun `writeSnapshot keeps other ext keys`() {
		val shift = shiftRow(ext = """{"foo":"bar"}""")
		val window = aggregator.windowOf(date, "08:00", "16:00")
		val result = HandFocusAggregator.AggregateResult(
			items = listOf(
				HandFocusItemVo(
					kind = "CRITICAL",
					kindLabel = "危急值",
					level = "ERROR",
					occurredAt = "2026-11-09T14:00",
					title = "危急值",
					detail = "血钾 6.8",
					bedNo = "12",
					patientName = "张三",
					cureNo = "C1",
					visitId = 1,
					sourceRef = "X1",
				),
			),
			skipped = 0,
		)

		aggregator.writeSnapshot(shift, user(), window, result, LocalDateTime.of(2026, 11, 9, 15, 0))

		verify(hands).updateExtProperties(
			eq(10L),
			check { json ->
				assertNotNull(json)
				assertTrue(json.contains("\"foo\":\"bar\""))
				assertTrue(json.contains("\"focus\""))
				assertTrue(json.contains("\"windowStart\":\"2026-11-09T08:00\""))
				assertTrue(json.contains("\"generatedBy\":\"护士\""))
			},
		)
	}

	@Test
	fun `readSnapshot parses items and times`() {
		val ext = """
			{"focus":{"generatedAt":"2026-11-09T15:00","generatedBy":"护士",
			"windowStart":"2026-11-09T08:00","windowEnd":"2026-11-09T16:00","skipped":2,
			"items":[{"kind":"ADVERSE","level":"ERROR","occurredAt":"2026-11-09T12:00",
			"title":"不良事件","detail":"跌倒（II 级）","bedNo":"03","patientName":"李四",
			"cureNo":"C2","visitId":2,"sourceRef":"AE1"}]}}
		""".trimIndent()
		val fallback = aggregator.windowOf(date, "08:00", "16:00")

		val snap = aggregator.readSnapshot(shiftRow(ext = ext), fallback)

		assertNotNull(snap)
		assertEquals("护士", snap!!.generatedBy)
		assertEquals(2, snap.skipped)
		assertEquals(1, snap.items.size)
		assertEquals("ADVERSE", snap.items[0].kind)
		assertEquals("不良事件", snap.items[0].kindLabel)
		assertEquals(2L, snap.items[0].visitId)
	}

	@Test
	fun `readSnapshot returns null when no focus node`() {
		val snap = aggregator.readSnapshot(
			shiftRow(ext = """{"windowStart":"2026-11-09T08:00"}"""),
			aggregator.windowOf(date, "08:00", "16:00"),
		)
		assertNull(snap)
	}

	private fun row(
		kind: String,
		at: LocalDateTime,
		title: String,
	) = HandFocusJdbcRepository.FocusRow(
		kind = kind,
		occurredAt = at,
		title = title,
		detail = title,
		bedNo = "01",
		patientName = "张三",
		cureNo = "C1",
		visitId = 1,
		sourceRef = null,
	)

	private fun shiftRow(ext: String?) = HandJdbcRepository.ShiftRow(
		id = 10,
		wardCode = "NK0101",
		wardName = "内科一病区",
		shiftDate = date,
		shiftType = "DAY",
		status = "DRAFT",
		fromEmpNo = "N1",
		fromName = "护士",
		toEmpNo = null,
		toName = null,
		submitTime = null,
		acceptTime = null,
		summary = "",
		inCount = 0,
		outCount = 0,
		criticalCount = 0,
		extProperties = ext,
	)

	private fun user() = LoginUser(
		id = 1,
		empNo = "N1",
		name = "护士",
		reserved = false,
		roles = listOf("NURSE"),
		permissions = listOf("handover:view"),
		dataScope = DataScope(all = false, wards = listOf("NK1W"), depts = emptyList()),
		defaultDeptId = 1,
		defaultDeptName = "内科一病区",
	)
}
