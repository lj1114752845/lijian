package com.ljq.nursing.modules.label.application

import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.label.infra.LabelPrintJdbcRepository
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
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LabelPrintServiceTest {

	@Mock lateinit var beds: BedJdbcRepository
	@Mock lateinit var labels: LabelPrintJdbcRepository
	lateinit var service: LabelPrintService

	@BeforeEach
	fun setUp() {
		service = LabelPrintService(beds, labels)
		whenever(beds.findEnabledWards()).thenReturn(
			listOf(
				BedJdbcRepository.WardRow(1, "W01", "HIS01", "演示病区", null, null, null),
			),
		)
	}

	@Test
	fun `blank ward returns empty without CALL`() {
		assertTrue(service.listPrintPatients(admin(), null).isEmpty())
		assertTrue(service.listPrintPatients(admin(), "  ").isEmpty())
		verify(labels, never()).findPrintPatients(any())
	}

	@Test
	fun `ward out of scope returns empty`() {
		val nurse = LoginUser(
			id = 2, empNo = "N1", name = "护士", reserved = false, roles = listOf("NURSE"),
			permissions = emptyList(),
			dataScope = DataScope(all = false, wards = listOf("OTHER"), depts = emptyList()),
			defaultDeptId = null, defaultDeptName = null,
		)
		assertTrue(service.listPrintPatients(nurse, "HIS01").isEmpty())
		verify(labels, never()).findPrintPatients(any())
	}

	@Test
	fun `in-scope ward calls procedure and drops blank cureNo`() {
		whenever(labels.findPrintPatients(eq(listOf("W01", "HIS01")))).thenReturn(
			listOf(
				mapOf("cureNo" to "C1", "name" to "张三", "displayLabel" to "01床 张三"),
				mapOf("cureNo" to "", "name" to "无号"),
			),
		)
		val out = service.listPrintPatients(admin(), "HIS01")
		assertEquals(1, out.size)
		assertEquals("C1", out[0]["cureNo"])
		verify(labels).findPrintPatients(eq(listOf("W01", "HIS01")))
	}

	private fun admin() = LoginUser(
		id = 1, empNo = "Admin", name = "超管", reserved = true, roles = listOf("ADMIN"),
		permissions = emptyList(),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null, defaultDeptName = null,
	)
}
