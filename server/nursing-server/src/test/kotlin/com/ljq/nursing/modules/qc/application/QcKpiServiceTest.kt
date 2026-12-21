package com.ljq.nursing.modules.qc.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.qc.api.dto.AdjustQcKpiValueRequest
import com.ljq.nursing.modules.qc.api.dto.EnsureQcKpiPeriodRequest
import com.ljq.nursing.modules.qc.api.dto.UpsertQcKpiTargetRequest
import com.ljq.nursing.modules.qc.domain.QcKpiCalcStatus
import com.ljq.nursing.modules.qc.infra.QcKpiJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcKpiStatsJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QcKpiServiceTest {

	@Mock
	lateinit var repo: QcKpiJdbcRepository

	@Mock
	lateinit var stats: QcKpiStatsJdbcRepository

	@Mock
	lateinit var realtime: RealtimePublisher

	private val mapper: ObjectMapper = jacksonObjectMapper()
	private lateinit var service: QcKpiService

	private val user = LoginUser(
		id = 1L,
		empNo = "QC1",
		name = "质控",
		reserved = true,
		roles = listOf("ADMIN"),
		permissions = listOf("qc:kpi:view", "qc:kpi:manage"),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)

	private val seedIndicators = listOf(
		indicator("NQI_07A", "跌倒发生率", "PER_MILL", BigDecimal("1000")),
		indicator("NQI_08", "院内压疮发生率", "PERCENT", BigDecimal("100")),
		indicator("NQI_06", "身体约束率", "PERCENT", BigDecimal("100")),
		indicator("NQI_09", "非计划拔管率", "PER_MILL", BigDecimal("1000")),
		indicator("NQI_AE", "已发生不良事件件数", "COUNT", BigDecimal.ONE),
	)

	@BeforeEach
	fun setUp() {
		service = QcKpiService(repo, stats, mapper, realtime)
		whenever(repo.listEnabledIndicators()).thenReturn(seedIndicators)
		whenever(repo.findIndicator(any())).thenAnswer { inv ->
			val code = (inv.arguments[0] as String).uppercase()
			seedIndicators.find { it.code == code }
		}
		whenever(repo.deleteValuesNotIn(any(), any())).thenReturn(0)
		whenever(repo.updatePeriodIndicators(any(), any(), any())).thenReturn(1)
	}

	@Test
	fun `listIndicators returns five NQI items`() {
		val list = service.listIndicators(user)
		assertEquals(5, list.size)
		assertTrue(list.any { it.code == "NQI_07A" })
		assertTrue(list.any { it.code == "NQI_AE" })
	}

	@Test
	fun `listPeriods returns valueCount without loading values`() {
		whenever(repo.listPeriods(eq(null), eq(null), anyOrNull(), eq(true))).thenReturn(
			listOf(
				QcKpiJdbcRepository.PeriodListRow(
					period = periodRow(3L, "CONFIRMED"),
					alertCount = 2,
					valueCount = 5,
				),
			),
		)

		val list = service.listPeriods(user, null, null)
		assertEquals(1, list.size)
		assertEquals(2, list[0].alertCount)
		assertEquals(5, list[0].valueCount)
		assertTrue(list[0].values.isEmpty())
		verify(repo, never()).listValues(any())
	}

	@Test
	fun `ensurePeriod rejects bad month key`() {
		val ex = assertThrows(BizException::class.java) {
			service.ensurePeriod(
				user,
				EnsureQcKpiPeriodRequest(periodType = "MONTH", periodKey = "2026/10", wardCode = "W1"),
			)
		}
		assertTrue(ex.message?.contains("YYYY-MM") == true)
	}

	@Test
	fun `ensurePeriod creates and recalcs five values`() {
		whenever(repo.findPeriod("MONTH", "2026-10", "W1")).thenReturn(null)
		whenever(repo.findWardName("W1")).thenReturn("一病区")
		whenever(
			repo.insertPeriod(
				eq("MONTH"),
				eq("2026-10"),
				eq(LocalDate.of(2026, 10, 1)),
				eq(LocalDate.of(2026, 11, 1)),
				eq("W1"),
				eq("一病区"),
				any(),
				any(),
			),
		).thenReturn(11L)
		whenever(repo.findPeriod(11L)).thenReturn(periodRow(11L, "DRAFT"))
		whenever(repo.listValues(11L)).thenReturn(emptyList())
		stubCalc()
		whenever(repo.findTarget(any(), anyOrNull())).thenReturn(
			QcKpiJdbcRepository.TargetRow(1, "NQI_07A", null, BigDecimal("0.5"), 1, null),
		)

		val id = service.ensurePeriod(
			user,
			EnsureQcKpiPeriodRequest(periodType = "MONTH", periodKey = "2026-10", wardCode = "W1"),
		)
		assertEquals(11L, id)
		verify(stats).callKpiCalc(eq("usp_qc_kpi_calc"), eq("W1"), any(), any())
		verify(repo).updatePeriodFacts(eq(11L), any(), any())
		verify(repo, times(seedIndicators.size)).upsertValue(
			eq(11L), any(), any(), any(), any(), anyOrNull(), any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `ensurePeriod subset only recalcs selected indicators`() {
		whenever(repo.findPeriod("QUARTER", "2026-Q4", "W1")).thenReturn(null)
		whenever(repo.findWardName("W1")).thenReturn("一病区")
		whenever(
			repo.insertPeriod(
				eq("QUARTER"),
				eq("2026-Q4"),
				eq(LocalDate.of(2026, 10, 1)),
				eq(LocalDate.of(2027, 1, 1)),
				eq("W1"),
				eq("一病区"),
				any(),
				any(),
			),
		).thenReturn(12L)
		whenever(repo.findPeriod(12L)).thenReturn(
			periodRow(
				12L,
				"DRAFT",
				periodType = "QUARTER",
				periodKey = "2026-Q4",
				rangeFrom = LocalDate.of(2026, 10, 1),
				rangeTo = LocalDate.of(2027, 1, 1),
				indicatorCodesJson = """["NQI_07A","NQI_AE"]""",
			),
		)
		whenever(repo.listValues(12L)).thenReturn(emptyList())
		stubCalc()
		whenever(repo.findTarget(any(), anyOrNull())).thenReturn(null)

		val id = service.ensurePeriod(
			user,
			EnsureQcKpiPeriodRequest(
				periodType = "QUARTER",
				periodKey = "2026-Q4",
				wardCode = "W1",
				indicatorCodes = listOf("NQI_07A", "NQI_AE"),
			),
		)
		assertEquals(12L, id)
		verify(repo, times(2)).upsertValue(
			eq(12L), any(), any(), any(), any(), anyOrNull(), any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `confirm publishes alert when over target`() {
		whenever(repo.findPeriod(11L)).thenReturn(periodRow(11L, "DRAFT"))
		whenever(repo.listValues(11L)).thenReturn(
			listOf(
				valueRow(alert = 1),
				valueRow(id = 2, code = "NQI_AE", alert = 0),
			),
		)
		whenever(repo.confirmPeriod(eq(11L), any())).thenReturn(1)

		service.confirm(user, 11L)
		verify(realtime).kpiChanged(
			eq("W1"), eq("CONFIRM_ALERT"), eq(11L), eq("MONTH"), eq("2026-10"), eq(1), anyOrNull(),
		)
	}

	@Test
	fun `confirm rejects when calc failed`() {
		whenever(repo.findPeriod(11L)).thenReturn(periodRow(11L, "DRAFT"))
		whenever(repo.listValues(11L)).thenReturn(
			listOf(valueRow(code = "NQI_07A", calcStatus = QcKpiCalcStatus.FAILED.code)),
		)
		val ex = assertThrows(BizException::class.java) { service.confirm(user, 11L) }
		assertTrue(ex.message?.contains("核算失败") == true)
		verify(realtime, never()).kpiChanged(any(), any(), any(), any(), any(), any(), anyOrNull())
	}

	@Test
	fun `confirm rejects when already confirmed`() {
		whenever(repo.findPeriod(11L)).thenReturn(periodRow(11L, "CONFIRMED"))
		val ex = assertThrows(BizException::class.java) { service.confirm(user, 11L) }
		assertTrue(ex.message?.contains("已确认") == true)
		verify(realtime, never()).kpiChanged(any(), any(), any(), any(), any(), any(), anyOrNull())
	}

	@Test
	fun `adjustValue marks mixed when differs from auto`() {
		whenever(repo.findPeriod(11L)).thenReturn(periodRow(11L, "DRAFT"))
		whenever(repo.listValues(11L)).thenReturn(
			listOf(
				valueRow(
					code = "NQI_07A",
					numerator = BigDecimal("1"),
					denominator = BigDecimal("1000"),
					autoNum = BigDecimal("1"),
					autoDen = BigDecimal("1000"),
				),
			),
		)
		whenever(repo.findTarget(eq("NQI_07A"), anyOrNull())).thenReturn(
			QcKpiJdbcRepository.TargetRow(1, "NQI_07A", null, BigDecimal("0.5"), 1, null),
		)

		service.adjustValue(
			user,
			11L,
			"NQI_07A",
			AdjustQcKpiValueRequest(numerator = BigDecimal("2"), denominator = BigDecimal("1000")),
		)
		verify(repo).upsertValue(
			eq(11L),
			eq("NQI_07A"),
			any(),
			eq(BigDecimal("2")),
			eq(BigDecimal("1000")),
			anyOrNull(),
			eq("PER_MILL"),
			eq("MIXED"),
			eq(BigDecimal("1")),
			eq(BigDecimal("1000")),
			anyOrNull(),
			any(),
			eq("OK"),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			any(),
		)
	}

	@Test
	fun `recalc uses period patients for NQI_08 and preserves mixed note`() {
		whenever(repo.findPeriod(11L)).thenReturn(periodRow(11L, "DRAFT"))
		stubCalc(
			listOf(
				QcKpiJdbcRepository.CalcResultRow("NQI_07A", BigDecimal.ONE, BigDecimal("1000")),
				QcKpiJdbcRepository.CalcResultRow("NQI_08", BigDecimal.ONE, BigDecimal("200")),
				QcKpiJdbcRepository.CalcResultRow("NQI_06", BigDecimal.ZERO, BigDecimal("1000")),
				QcKpiJdbcRepository.CalcResultRow("NQI_09", BigDecimal.ZERO, BigDecimal("1000")),
				QcKpiJdbcRepository.CalcResultRow("NQI_AE", BigDecimal.ONE, BigDecimal.ONE),
			),
		)
		whenever(repo.listValues(11L)).thenReturn(
			listOf(
				valueRow(
					code = "NQI_08",
					alert = 0,
					numerator = BigDecimal.ONE,
					denominator = BigDecimal("100"),
					autoNum = BigDecimal.ONE,
					autoDen = BigDecimal("100"),
				).let {
					it.copy(source = "MIXED", note = "人工核验：含转入")
				},
			),
		)
		whenever(repo.findTarget(any(), anyOrNull())).thenReturn(null)

		service.recalc(user, 11L)

		verify(repo).upsertValue(
			eq(11L),
			eq("NQI_08"),
			any(),
			eq(BigDecimal("1")),
			eq(BigDecimal("200")),
			anyOrNull(),
			eq("PERCENT"),
			eq("AUTO"),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			any(),
			eq("OK"),
			anyOrNull(),
			anyOrNull(),
			eq("人工核验：含转入"),
			any(),
		)
	}

	@Test
	fun `hospital target rejected for head nurse`() {
		val head = user.copy(
			reserved = false,
			roles = listOf("HEAD_NURSE"),
			permissions = listOf("qc:kpi:view", "qc:kpi:manage"),
		)
		val ex = assertThrows(BizException::class.java) {
			service.upsertTarget(
				head,
				UpsertQcKpiTargetRequest(indicatorCode = "NQI_07A", wardCode = null, targetValue = BigDecimal("1")),
			)
		}
		assertTrue(ex.message?.contains("全院目标") == true)
	}

	@Test
	fun `listAlertsForWard scopes by ward and passes min range`() {
		val nurse = user.copy(
			reserved = false,
			permissions = listOf("clinical:qc-kpi"),
			dataScope = DataScope(all = false, wards = listOf("W1"), depts = emptyList()),
		)
		whenever(repo.listConfirmedAlerts(eq(listOf("W1")), eq(false), any())).thenReturn(
			listOf(
				QcKpiJdbcRepository.AlertRow(
					valueId = 1,
					periodId = 11,
					periodType = "MONTH",
					periodKey = "2026-10",
					wardCode = "W1",
					wardName = "一病区",
					indicatorCode = "NQI_07A",
					indicatorName = "跌倒发生率",
					rate = BigDecimal("1.5"),
					unit = "PER_MILL",
					targetValue = BigDecimal("0.5"),
					numerator = BigDecimal("2"),
					denominator = BigDecimal("1000"),
				),
			),
		)
		val alerts = service.listAlertsForWard(nurse)
		assertEquals(1, alerts.size)
		assertEquals("NQI_07A", alerts[0].indicatorCode)
		assertEquals("MONTH", alerts[0].periodType)
		assertEquals("2026-10", alerts[0].periodKey)
		assertFalse(alerts[0].rate == null)
		verify(repo).listConfirmedAlerts(eq(listOf("W1")), eq(false), any())
	}

	private fun stubCalc(
		rows: List<QcKpiJdbcRepository.CalcResultRow> = listOf(
			QcKpiJdbcRepository.CalcResultRow("NQI_07A", BigDecimal.ONE, BigDecimal("1000")),
			QcKpiJdbcRepository.CalcResultRow("NQI_08", BigDecimal.ZERO, BigDecimal("100")),
			QcKpiJdbcRepository.CalcResultRow("NQI_06", BigDecimal.ZERO, BigDecimal("1000")),
			QcKpiJdbcRepository.CalcResultRow("NQI_09", BigDecimal.ZERO, BigDecimal("1000")),
			QcKpiJdbcRepository.CalcResultRow("NQI_AE", BigDecimal.ONE, BigDecimal.ONE),
		),
	) {
		whenever(stats.callKpiCalc(any(), any(), any(), any())).thenReturn(rows)
		whenever(repo.updatePeriodFacts(any(), any(), any())).thenReturn(1)
	}

	private fun indicator(
		code: String,
		name: String,
		unit: String,
		multiplier: BigDecimal,
	) = QcKpiJdbcRepository.IndicatorRow(
		code = code,
		name = name,
		unitCode = unit,
		unitLabel = when (unit) {
			"PER_MILL" -> "‰"
			"PERCENT" -> "%"
			else -> "件"
		},
		multiplier = multiplier,
		rateScale = if (unit == "COUNT") 0 else 6,
		direction = "DOWN",
		enabled = 1,
		sortOrder = 10,
		description = name,
		calcProc = "usp_qc_kpi_calc",
		formulaRev = 1,
	)

	private fun periodRow(
		id: Long,
		status: String,
		periodType: String = "MONTH",
		periodKey: String = "2026-10",
		rangeFrom: LocalDate = LocalDate.of(2026, 10, 1),
		rangeTo: LocalDate = LocalDate.of(2026, 11, 1),
		indicatorCodesJson: String = """["NQI_07A","NQI_08","NQI_06","NQI_09","NQI_AE"]""",
	) = QcKpiJdbcRepository.PeriodRow(
		id = id,
		periodType = periodType,
		periodKey = periodKey,
		rangeFrom = rangeFrom,
		rangeTo = rangeTo,
		wardCode = "W1",
		wardName = "一病区",
		status = status,
		indicatorCodesJson = indicatorCodesJson,
		remark = null,
		confirmedAt = null,
		confirmedBy = null,
		confirmedName = null,
		createTime = Instant.parse("2026-10-01T00:00:00Z"),
		updateTime = null,
	)

	private fun valueRow(
		id: Long = 1,
		code: String = "NQI_07A",
		alert: Int = 0,
		numerator: BigDecimal = BigDecimal.ONE,
		denominator: BigDecimal = BigDecimal("1000"),
		autoNum: BigDecimal? = numerator,
		autoDen: BigDecimal? = denominator,
		calcStatus: String = "OK",
	) = QcKpiJdbcRepository.ValueRow(
		id = id,
		periodId = 11,
		indicatorCode = code,
		indicatorName = code,
		numerator = numerator,
		denominator = denominator,
		rate = BigDecimal.ONE,
		unit = when (code) {
			"NQI_AE" -> "COUNT"
			"NQI_08", "NQI_06" -> "PERCENT"
			else -> "PER_MILL"
		},
		source = "AUTO",
		autoNumerator = autoNum,
		autoDenominator = autoDen,
		targetValue = BigDecimal("0.5"),
		alert = alert,
		calcStatus = calcStatus,
		errorMessage = null,
		formulaRev = 1,
		note = null,
	)
}
