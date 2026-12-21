package com.ljq.nursing.modules.labexam.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.allergy.infra.AllergyJdbcRepository
import com.ljq.nursing.modules.bed.application.WardDataScope
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.critical.api.dto.CriticalValueVo
import com.ljq.nursing.modules.critical.application.CriticalValueService
import com.ljq.nursing.modules.orderexec.infra.HisLabExamJdbcRepository
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import java.time.Instant

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LabExamServiceTest {

	@Mock lateinit var labs: HisLabExamJdbcRepository
	@Mock lateinit var allergyRepo: AllergyJdbcRepository
	@Mock lateinit var beds: BedJdbcRepository
	@Mock lateinit var criticalValues: CriticalValueService

	lateinit var service: LabExamService

	@BeforeEach
	fun setUp() {
		service = LabExamService(labs, allergyRepo, WardDataScope(beds), criticalValues)
	}

	@Test
	fun `bundle returns lab items and exam reports`() {
		whenever(allergyRepo.findVisitByCureNo("ZY1")).thenReturn(
			AllergyJdbcRepository.VisitContext(1, "P1", "MR1", "ZY1", "W1"),
		)
		whenever(labs.listLabReports("ZY1")).thenReturn(
			listOf(
				HisLabExamJdbcRepository.LabReportRow("LR1", "ZY1", "LAB1", Instant.parse("2026-10-05T08:00:00Z"), "钱医生", "http://lis.local/r/LR1.pdf"),
			),
		)
		whenever(labs.listLabItemsByReportIds(listOf("LR1"))).thenReturn(
			mapOf(
				"LR1" to listOf(
					HisLabExamJdbcRepository.LabItemRow("K", "血钾", "4.2", "mmol/L", "3.5-5.5", "N"),
				),
			),
		)
		whenever(labs.listExamReports("ZY1")).thenReturn(
			listOf(
				HisLabExamJdbcRepository.ExamReportRow(
					"ER1", "ZY1", "EX1", "CT_CHEST", "胸部CT平扫",
					"双肺纹理清晰", "未见明显异常", Instant.parse("2026-10-05T08:00:00Z"), "钱医生",
					"http://pacs.local/i/ER1", "IMG-1",
				),
			),
		)
		val bundle = service.bundle(admin(), "ZY1")
		assertEquals(1, bundle.labs.size)
		assertEquals("血钾", bundle.labs[0].items[0].itemName)
		assertEquals("mmol/L", bundle.labs[0].items[0].resultUnit)
		assertEquals("http://lis.local/r/LR1.pdf", bundle.labs[0].sourceUrl)
		assertEquals(1, bundle.exams.size)
		assertEquals("未见明显异常", bundle.exams[0].conclusion)
		assertEquals("http://pacs.local/i/ER1", bundle.exams[0].reportImageUrl)
		assertEquals("IMG-1", bundle.exams[0].imageNo)
	}

	@Test
	fun `bundle rejects blank cureNo`() {
		val ex = assertThrows(BizException::class.java) { service.bundle(admin(), "  ") }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `bundle rejects missing visit`() {
		whenever(allergyRepo.findVisitByCureNo("ZY-NONE")).thenReturn(null)
		val ex = assertThrows(BizException::class.java) { service.bundle(admin(), "ZY-NONE") }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `bundle rejects visit outside ward scope`() {
		whenever(allergyRepo.findVisitByCureNo("ZY1")).thenReturn(
			AllergyJdbcRepository.VisitContext(1, "P1", "MR1", "ZY1", "W99"),
		)
		whenever(beds.findEnabledWards()).thenReturn(emptyList())
		val user = LoginUser(
			id = 2,
			empNo = "N1",
			name = "护士",
			reserved = false,
			roles = listOf("NURSE"),
			permissions = emptyList(),
			dataScope = DataScope(all = false, wards = listOf("W1"), depts = emptyList()),
			defaultDeptId = null,
			defaultDeptName = null,
		)
		val ex = assertThrows(BizException::class.java) { service.bundle(user, "ZY1") }
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
	}

	@Test
	fun `bundle includes critical value records with sign-off status`() {
		whenever(allergyRepo.findVisitByCureNo("ZY1")).thenReturn(
			AllergyJdbcRepository.VisitContext(1, "P1", "MR1", "ZY1", "W1"),
		)
		whenever(labs.listLabReports("ZY1")).thenReturn(emptyList())
		whenever(labs.listLabItemsByReportIds(emptyList())).thenReturn(emptyMap())
		whenever(labs.listExamReports("ZY1")).thenReturn(emptyList())
		val reportAt = Instant.parse("2026-11-23T02:00:00Z")
		whenever(criticalValues.records("ZY1")).thenReturn(
			listOf(
				criticalRow(reportAt, 1, reportAt.plusSeconds(600), "王护士"),
				criticalRow(reportAt, -1),
			),
		)

		val bundle = service.bundle(admin(), "ZY1")

		assertEquals(2, bundle.criticalValues.size)
		val signed = bundle.criticalValues[0]
		assertEquals("LAB", signed.kind)
		assertEquals("血钾", signed.itemName)
		assertEquals("6.8", signed.resultValue)
		assertEquals("mmol/L", signed.resultUnit)
		assertEquals("王护士", signed.signOffName)
		assertEquals(10L, signed.responseMinutes)
		val pending = bundle.criticalValues[1]
		assertEquals(-1, pending.status)
		assertNull(pending.responseMinutes)
		assertNull(pending.signOffBy)
	}

	private fun criticalRow(
		reportAt: Instant,
		status: Int,
		signOffAt: Instant? = null,
		signOffName: String? = null,
	) = CriticalValueVo(
		id = "CV-$status-$signOffAt",
		criticalId = "CR1",
		kind = "LAB",
		status = status,
		cureNo = "ZY1",
		patientId = "P1",
		visitId = "V1",
		itemName = "血钾",
		resultValue = "6.8",
		resultUnit = "mmol/L",
		criticalLevel = "H",
		reportTime = reportAt,
		dueTime = reportAt.plusSeconds(1800),
		signOffAt = signOffAt,
		signOffBy = if (signOffAt != null) "N01" else null,
		signOffName = signOffName,
		responseMinutes = if (signOffAt != null) 10L else null,
	)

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
