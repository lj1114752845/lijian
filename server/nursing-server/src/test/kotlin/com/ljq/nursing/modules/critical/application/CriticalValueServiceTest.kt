package com.ljq.nursing.modules.critical.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bed.application.WardDataScope
import com.ljq.nursing.modules.bed.application.WardScope
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.critical.infra.CriticalValueJdbcRepository
import com.ljq.nursing.modules.critical.infra.CriticalValueJdbcRepository.CriticalValueRow
import com.ljq.nursing.modules.patient.infra.core.CoreVisitJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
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
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import java.time.Instant

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CriticalValueServiceTest {

	@Mock lateinit var criticals: CriticalValueJdbcRepository
	@Mock lateinit var beds: BedJdbcRepository
	@Mock lateinit var visits: CoreVisitJdbcRepository
	@Mock lateinit var realtime: RealtimePublisher

	lateinit var service: CriticalValueService

	@BeforeEach
	fun setUp() {
		service = CriticalValueService(criticals, WardScope(beds), WardDataScope(beds), visits, realtime)
		stubWard()
	}

	@Test
	fun `alerts returns open criticals for duty nurse and falls back to all`() {
		whenever(criticals.findOpenAlertsByWardKeys(any(), any())).thenReturn(
			listOf(
				row("CV-MINE", dutyNurse = "N01"),
				row("CV-OTHER", dutyNurse = "N02"),
				row("CV-NOBODY", dutyNurse = null),
			),
		)
		val alerts = service.alerts(nurse("N01"), "W1")
		assertEquals(listOf("CV-MINE", "CV-NOBODY"), alerts.map { it.id })
	}

	@Test
	fun `alerts blank ward rejected`() {
		val ex = assertThrows(BizException::class.java) { service.alerts(nurse("N01"), " ") }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `alerts ward outside scope returns empty`() {
		val limited = nurse("N01", all = false, wards = listOf("W99"))
		assertTrue(service.alerts(limited, "W1").isEmpty())
		verify(criticals, never()).findOpenAlertsByWardKeys(any(), any())
	}

	@Test
	fun `sign updates open critical and publishes task changed`() {
		whenever(criticals.findById("CV1")).thenReturn(row("CV1", dutyNurse = "N01"))
		whenever(criticals.signOff(eq("CV1"), any())).thenReturn(1)

		val result = service.sign(nurse("N01"), "CV1")

		assertEquals("CV1", result.id)
		assertEquals(1, result.status)
		verify(realtime).taskChanged(
			cureNo = eq("C1"),
			op = eq("COMPLETE"),
			taskId = eq("CV1"),
			status = eq(1),
			wardCode = anyOrNull(),
			excludeConnectionId = anyOrNull(),
		)
	}

	@Test
	fun `sign uses current visit ward after transfer`() {
		whenever(criticals.findById("CV1")).thenReturn(row("CV1", dutyNurse = "N01"))
		whenever(visits.findWardCodeByCureNo("C1")).thenReturn("W2")
		whenever(criticals.signOff(eq("CV1"), any())).thenReturn(1)
		whenever(beds.findEnabledWards()).thenReturn(
			listOf(
				BedJdbcRepository.WardRow(1L, "W1", "H-W1", "一病区", null, null, null),
				BedJdbcRepository.WardRow(2L, "W2", "H-W2", "二病区", null, null, null),
			),
		)

		val result = service.sign(nurse("N01", all = false, wards = listOf("W2")), "CV1")

		assertEquals("CV1", result.id)
	}

	@Test
	fun `sign missing critical rejected`() {
		whenever(criticals.findById("CV-NONE")).thenReturn(null)
		val ex = assertThrows(BizException::class.java) { service.sign(nurse("N01"), "CV-NONE") }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `sign already signed conflicts`() {
		whenever(criticals.findById("CV1")).thenReturn(row("CV1", status = 1, dutyNurse = "N01"))
		val ex = assertThrows(BizException::class.java) { service.sign(nurse("N01"), "CV1") }
		assertEquals(ApiCodes.CONFLICT, ex.code)
	}

	@Test
	fun `sign another duty nurse forbidden`() {
		whenever(criticals.findById("CV1")).thenReturn(row("CV1", dutyNurse = "N02"))
		val ex = assertThrows(BizException::class.java) { service.sign(nurse("N01"), "CV1") }
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
	}

	@Test
	fun `sign concurrent update conflicts`() {
		whenever(criticals.findById("CV1")).thenReturn(row("CV1", dutyNurse = "N01"))
		whenever(criticals.signOff(eq("CV1"), any())).thenReturn(0)
		val ex = assertThrows(BizException::class.java) { service.sign(nurse("N01"), "CV1") }
		assertEquals(ApiCodes.CONFLICT, ex.code)
		verify(realtime, never()).taskChanged(anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
	}

	@Test
	fun `records maps sign-off and overdue`() {
		val reportAt = Instant.parse("2026-11-23T02:00:00Z")
		whenever(criticals.findByCureNo("C1", 50)).thenReturn(
			listOf(
				row("CV1", reportAt = reportAt, status = 1, signOffAt = reportAt.plusSeconds(600)),
				row("CV2", reportAt = reportAt, dueTime = reportAt.minusSeconds(60)),
			),
		)
		val records = service.records("C1")
		assertEquals(10L, records[0].responseMinutes)
		assertNull(records[1].responseMinutes)
		assertTrue(records[1].overdue)
	}

	private fun stubWard() {
		whenever(beds.findEnabledWards()).thenReturn(
			listOf(
				BedJdbcRepository.WardRow(
					id = 1, code = "W1", hisCode = "H-W1", name = "一病区",
					parentId = null, parentCode = null, parentName = null,
				),
			),
		)
	}

	private fun row(
		id: String,
		status: Int = -1,
		dutyNurse: String? = null,
		reportAt: Instant = Instant.parse("2026-11-23T02:00:00Z"),
		dueTime: Instant = Instant.parse("2026-11-23T02:30:00Z"),
		signOffAt: Instant? = null,
	) = CriticalValueRow(
		id = id,
		criticalId = "CR-$id",
		kind = "LAB",
		status = status,
		patientId = "P1",
		visitId = "V1",
		cureNo = "C1",
		wardCode = "W1",
		itemCode = "K",
		itemName = "血钾",
		resultValue = "6.8",
		resultUnit = "mmol/L",
		criticalLevel = "HIGH",
		applyNo = "A1",
		notifyRemark = null,
		reportTime = reportAt,
		dueTime = dueTime,
		signOffAt = signOffAt,
		signOffBy = null,
		signOffName = null,
		payload = null,
		bedNo = "03",
		patientName = "张三",
		dutyNurseEmpNo = dutyNurse,
	)

	private fun nurse(
		empNo: String,
		all: Boolean = true,
		wards: List<String> = emptyList(),
	) = LoginUser(
		id = 2,
		empNo = empNo,
		name = "护士",
		reserved = false,
		roles = listOf("NURSE"),
		permissions = emptyList(),
		dataScope = DataScope(all = all, wards = wards, depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)
}
