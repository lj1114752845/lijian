package com.ljq.nursing.modules.dash.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.dash.infra.DashProcJdbcRepository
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
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DashProcServiceTest {

	@Mock
	lateinit var procs: DashProcJdbcRepository

	@Mock
	lateinit var beds: BedJdbcRepository

	lateinit var service: DashProcService

	private val nk1 = BedJdbcRepository.WardRow(
		id = 1,
		code = "NK1W",
		hisCode = "NK0101",
		name = "内科一病区",
		parentId = 10,
		parentCode = "NK",
		parentName = "内科",
	)

	@BeforeEach
	fun setUp() {
		service = DashProcService(procs, beds)
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))
	}

	@Test
	fun `rejects non usp procedure name`() {
		assertThrows(BizException::class.java) {
			service.call(admin(), "drop_table", emptyList())
		}
		verify(procs, never()).call(any(), any())
	}

	@Test
	fun `procedure argument mismatch returns 400 not 500`() {
		// O-07：存储过程参数个数不符的 SQL 错误属入参问题，应 400 而非冒 500
		whenever(procs.call(eq("usp_qc_home_summary"), any()))
			.thenThrow(org.springframework.jdbc.UncategorizedSQLException("CALL", null, java.sql.SQLException("Incorrect number of arguments for PROCEDURE usp_qc_home_summary; expected 3, got 0")))
		val ex = assertThrows(BizException::class.java) {
			service.call(admin(), "usp_qc_home_summary", emptyList())
		}
		assertEquals(com.ljq.nursing.common.api.ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("参数不匹配"))
	}

	@Test
	fun `rejects at-token args`() {
		assertThrows(BizException::class.java) {
			service.call(admin(), "usp_bed_board_list", listOf("@WardCode"))
		}
		verify(procs, never()).call(any(), any())
	}

	@Test
	fun `ward literal expands to code and his_code csv`() {
		val captors = argumentCaptor<List<String>>()
		whenever(procs.call(eq("usp_bed_board_list"), captors.capture())).thenReturn(
			listOf(mapOf("bed_no" to "01", "patient_name" to "张三")),
		)

		val rows = service.call(
			admin(),
			"usp_bed_board_list",
			listOf("NK0101"),
		)

		assertEquals(1, rows.size)
		assertEquals(listOf("NK1W,NK0101"), captors.firstValue)
	}

	@Test
	fun `ward outside scope returns empty without call`() {
		val other = BedJdbcRepository.WardRow(
			id = 99,
			code = "OTHER",
			hisCode = "OT99",
			name = "外院",
			parentId = null,
			parentCode = null,
			parentName = null,
		)
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, other))
		val result = service.call(
			scopedUser(),
			"usp_bed_board_list",
			listOf("OTHER"),
		)
		assertTrue(result.isEmpty())
		verify(procs, never()).call(any(), any())
	}

	@Test
	fun `multi-ward arg with one out-of-scope key rejects whole call`() {
		val other = BedJdbcRepository.WardRow(
			id = 99,
			code = "OTHER",
			hisCode = "OT99",
			name = "外院",
			parentId = null,
			parentCode = null,
			parentName = null,
		)
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, other))

		val result = service.call(
			scopedUser(),
			"usp_bed_board_list",
			listOf("NK1W,OTHER"),
		)

		assertTrue(result.isEmpty(), "任一 key 越权须整次拒绝，不得部分执行")
		verify(procs, never()).call(any(), any())
	}

	@Test
	fun `multi-ward arg expands union csv of all wards`() {
		val nk2 = BedJdbcRepository.WardRow(
			id = 2,
			code = "NK2W",
			hisCode = "NK0102",
			name = "内科二病区",
			parentId = 10,
			parentCode = "NK",
			parentName = "内科",
		)
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2))
		val captors = argumentCaptor<List<String>>()
		whenever(procs.call(eq("usp_bed_board_list"), captors.capture())).thenReturn(emptyList())

		service.call(admin(), "usp_bed_board_list", listOf("NK1W,NK2W"))

		assertEquals(listOf("NK1W,NK0101,NK2W,NK0102"), captors.firstValue)
	}

	@Test
	fun `mixed ward and literal keys keeps literal parts`() {
		val captors = argumentCaptor<List<String>>()
		whenever(procs.call(eq("usp_bed_board_list"), captors.capture())).thenReturn(emptyList())

		service.call(admin(), "usp_bed_board_list", listOf("NK1W,2026-11"))

		assertEquals(listOf("NK1W,NK0101,2026-11"), captors.firstValue)
	}

	@Test
	fun `multi-ward arg rejects when second key out of scope even if first denied`() {
		val other = BedJdbcRepository.WardRow(
			id = 99,
			code = "OTHER",
			hisCode = "OT99",
			name = "外院",
			parentId = null,
			parentCode = null,
			parentName = null,
		)
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, other))

		val result = service.call(
			scopedUser(),
			"usp_bed_board_list",
			listOf("OTHER,NK1W"),
		)

		assertTrue(result.isEmpty())
		verify(procs, never()).call(any(), any())
	}

	@Test
	fun `literal args pass through`() {
		val captors = argumentCaptor<List<String>>()
		whenever(procs.call(eq("usp_dash_demo"), captors.capture())).thenReturn(emptyList())

		service.call(admin(), "usp_dash_demo", listOf("hello"))

		assertEquals(listOf("hello"), captors.firstValue)
	}

	private fun admin() = LoginUser(
		id = 1,
		empNo = "A01",
		name = "管理员",
		reserved = true,
		roles = emptyList(),
		permissions = emptyList(),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)

	private fun scopedUser() = LoginUser(
		id = 2,
		empNo = "N01",
		name = "护士",
		reserved = false,
		roles = emptyList(),
		permissions = listOf("dash:view"),
		dataScope = DataScope(all = false, wards = listOf("NK1W"), depts = emptyList()),
		defaultDeptId = 1,
		defaultDeptName = "内科一病区",
	)
}
