package com.ljq.nursing.modules.bed.application

import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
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
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * 床位卡按病区过滤：直接测 BedService，不启 HTTP。
 * 回归：wardCode=NK0101 不得返回妇产/外科等其它病区病人。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BedServiceTest {

	@Mock
	lateinit var beds: BedJdbcRepository

	@Mock
	lateinit var metadata: MetadataJdbcRepository

	lateinit var service: BedService

	private val nk1 = ward(1, "NK1W", "NK0101", "内科一病区", "NK")
	private val nk2 = ward(2, "NK2W", "NK0102", "内科二病区", "NK")
	private val fck1 = ward(3, "FCK1W", "FCK0101", "妇产科病区", "FCK")

	@BeforeEach
	fun setUp() {
		service = BedService(beds, metadata)
		whenever(metadata.findEnabled("NURSE_LEVEL")).thenReturn(emptyList())
	}

	@Test
	fun `listPatients by his_code only returns that ward`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2, fck1))
		val captors = argumentCaptor<Collection<String>>()
		whenever(beds.findBoardVisits(captors.capture())).thenReturn(
			listOf(visit(101, "NK0101", "NK1W", "陈勇", "CNK1W1001")),
		)

		val result = service.listPatients(adminUser(), "NK0101")

		assertEquals(1, result.size)
		assertEquals("CNK1W1001", result[0].cureNo)
		assertEquals("NK0101", result[0].wardId)
		val keys = captors.firstValue.map { it.uppercase() }.toSet()
		assertEquals(setOf("NK1W", "NK0101"), keys)
		assertTrue("FCK1W" !in keys)
		assertTrue("NK2W" !in keys)
	}

	@Test
	fun `listPatients by sys code NK1W also works`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2, fck1))
		whenever(beds.findBoardVisits(any())).thenReturn(
			listOf(visit(101, "NK0101", "NK1W", "陈勇", "CNK1W1001")),
		)

		val result = service.listPatients(adminUser(), "NK1W")

		assertEquals(1, result.size)
		assertEquals("NK0101", result[0].wardId)
		verify(beds).findBoardVisits(check { keys ->
			assertTrue(keys.any { it.equals("NK1W", true) })
			assertTrue(keys.any { it.equals("NK0101", true) })
		})
	}

	@Test
	fun `listPatients unknown ward returns empty and does not query all visits`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2, fck1))

		val result = service.listPatients(adminUser(), "NOT_EXIST")

		assertTrue(result.isEmpty())
		verify(beds, never()).findBoardVisits(any())
	}

	@Test
	fun `listPatients by cureNo returns only that patient`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2, fck1))
		whenever(beds.findOnBedVisitByCureNo("CNK1W1009")).thenReturn(
			visit(209, "NK0101", "NK1W", "周伟", "CNK1W1009"),
		)
		val captors = argumentCaptor<Collection<String>>()
		whenever(beds.findBoardVisits(captors.capture())).thenReturn(
			listOf(
				visit(209, "NK0101", "NK1W", "周伟", "CNK1W1009"),
				visit(101, "NK0101", "NK1W", "陈勇", "CNK1W1001"),
			),
		)

		val result = service.listPatients(adminUser(), null, "CNK1W1009")

		// 传 cureNo 只回这一条：返回全病区会让调用方（移动端 list.first）拿到隔壁床
		assertEquals(1, result.size)
		assertEquals("CNK1W1009", result[0].cureNo)
		val keys = captors.firstValue.map { it.uppercase() }.toSet()
		assertEquals(setOf("NK1W", "NK0101"), keys)
		assertTrue("FCK1W" !in keys)
	}

	@Test
	fun `listPatients by cureNo not in ward returns empty not whole ward`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))
		whenever(beds.findOnBedVisitByCureNo("CNK1W1009")).thenReturn(
			visit(209, "NK0101", "NK1W", "周伟", "CNK1W1009"),
		)
		whenever(beds.findBoardVisits(any())).thenReturn(
			listOf(visit(101, "NK0101", "NK1W", "陈勇", "CNK1W1001")),
		)

		val result = service.listPatients(adminUser(), null, "CNK1W1009")

		assertTrue(result.isEmpty())
	}

	@Test
	fun `listPatients by cureNo outside scope returns empty`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))
		whenever(beds.findOnBedVisitByCureNo("CFCK1W1001")).thenReturn(
			visit(301, "FCK0101", "FCK1W", "李梅", "CFCK1W1001"),
		)

		val result = service.listPatients(
			LoginUser(
				id = 2,
				empNo = "NNK1W1",
				name = "护士",
				reserved = false,
				roles = listOf("NURSE"),
				permissions = listOf("beds:view"),
				dataScope = DataScope(all = false, wards = listOf("NK1W"), depts = emptyList()),
				defaultDeptId = 1,
				defaultDeptName = "内科一病区",
			),
			null,
			"CFCK1W1001",
		)

		assertTrue(result.isEmpty())
		verify(beds, never()).findBoardVisits(any())
	}

	@Test
	fun `listPatients without wardCode uses all allowed wards keys`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2))
		val captors = argumentCaptor<Collection<String>>()
		whenever(beds.findBoardVisits(captors.capture())).thenReturn(emptyList())

		service.listPatients(adminUser(), null)

		val keys = captors.firstValue.map { it.uppercase() }.toSet()
		assertEquals(setOf("NK1W", "NK0101", "NK2W", "NK0102"), keys)
	}

	@Test
	fun `listPatients respects data scope for non-admin`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2, fck1))
		val captors = argumentCaptor<Collection<String>>()
		whenever(beds.findBoardVisits(captors.capture())).thenReturn(emptyList())

		val nurse = LoginUser(
			id = 2,
			empNo = "NNK1W1",
			name = "护士",
			reserved = false,
			roles = listOf("NURSE"),
			permissions = listOf("beds:view"),
			dataScope = DataScope(all = false, wards = listOf("NK1W"), depts = emptyList()),
			defaultDeptId = 1,
			defaultDeptName = "内科一病区",
		)
		service.listPatients(nurse, null)

		val keys = captors.firstValue.map { it.uppercase() }.toSet()
		assertEquals(setOf("NK1W", "NK0101"), keys)
		assertTrue("NK2W" !in keys)
	}

	@Test
	fun `listPatients ward outside scope returns empty`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2, fck1))

		val nurse = LoginUser(
			id = 2,
			empNo = "NNK1W1",
			name = "护士",
			reserved = false,
			roles = listOf("NURSE"),
			permissions = listOf("beds:view"),
			dataScope = DataScope(all = false, wards = listOf("NK1W"), depts = emptyList()),
			defaultDeptId = 1,
			defaultDeptName = "内科一病区",
		)
		val result = service.listPatients(nurse, "FCK0101")

		assertTrue(result.isEmpty())
		verify(beds, never()).findBoardVisits(any())
	}

	@Test
	fun `listPatients maps duty doctor and nurse from visit`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))
		whenever(beds.findBoardVisits(any())).thenReturn(
			listOf(
				visit(101, "NK0101", "NK1W", "陈勇", "CNK1W1001").copy(
					dutyDoctorEmpNo = "D1",
					dutyDoctorName = "王医生",
					dutyNurseEmpNo = "N1",
					dutyNurseName = "赵护士",
				),
			),
		)

		val result = service.listPatients(adminUser(), "NK0101")

		assertEquals(1, result[0].doctors.size)
		assertEquals("D1", result[0].doctors[0].empNo)
		assertEquals("王医生", result[0].doctors[0].name)
		assertEquals(1, result[0].nurses.size)
		assertEquals("N1", result[0].nurses[0].empNo)
		assertEquals("赵护士", result[0].nurses[0].name)
	}

	@Test
	fun `listPatients recent_out uses discharged range and maps stay out`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))
		whenever(beds.findRecentOutVisits(any(), any(), any())).thenReturn(
			listOf(visit(201, "NK0101", "NK1W", "出院人", "CNK1W2001").copy(status = "OUT")),
		)

		val result = service.listPatients(
			adminUser(),
			"NK0101",
			mode = "recent_out",
			outFrom = "2026-10-08",
			outTo = "2026-10-14",
		)

		assertEquals(1, result.size)
		assertEquals("out", result[0].stayStatus)
		verify(beds).findRecentOutVisits(
			check { keys -> assertTrue(keys.any { it.equals("NK0101", true) }) },
			eq(LocalDate.of(2026, 10, 8).atStartOfDay()),
			eq(LocalDateTime.of(LocalDate.of(2026, 10, 14), LocalTime.MAX)),
		)
		verify(beds, never()).findBoardVisits(any())
	}

	@Test
	fun `listPatients recent_out rejects inverted range`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))

		val ex = assertThrows(BizException::class.java) {
			service.listPatients(
				adminUser(),
				"NK0101",
				mode = "recent_out",
				outFrom = "2026-10-14",
				outTo = "2026-10-08",
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(beds, never()).findRecentOutVisits(any(), any(), any())
	}

	private fun adminUser() = LoginUser(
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

	private fun ward(
		id: Long,
		code: String,
		his: String,
		name: String,
		parentCode: String,
	) = BedJdbcRepository.WardRow(
		id = id,
		code = code,
		hisCode = his,
		name = name,
		parentId = 10,
		parentCode = parentCode,
		parentName = parentCode,
	)

	private fun visit(
		id: Long,
		wardHis: String,
		wardSys: String,
		name: String,
		cureNo: String,
	) = BedJdbcRepository.VisitRow(
		visitId = id,
		patientId = "P$id",
		bedNo = "01",
		patientName = name,
		ageText = "30岁",
		sex = "男",
		cureNo = cureNo,
		inDiag = "高血压",
		mainDiag = "高血压",
		inTime = LocalDateTime.of(2026, 9, 12, 8, 0),
		nurseLevel = "II",
		status = "IN",
		wardCode = wardHis,
		wardDeptCode = wardSys,
		insuranceType = "",
		skinTest = "",
		riskTags = "",
		deptCode = "NK01",
		deptName = "内科",
		admitSource = "门诊",
		dangerLevel = "",
	)
}
