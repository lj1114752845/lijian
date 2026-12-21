package com.ljq.nursing.modules.qc.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.dash.infra.DashProcJdbcRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@ExtendWith(MockitoExtension::class)
class QcHomeChartServiceTest {
	@Mock
	lateinit var procs: DashProcJdbcRepository

	lateinit var service: QcHomeChartService

	@BeforeEach
	fun setUp() {
		service = QcHomeChartService(procs)
	}

	@Test
	fun `call usp with literal args`() {
		whenever(procs.call(eq("usp_qc_home_adverse_trend"), any())).thenReturn(
			listOf(mapOf("day_key" to "2026-10-21", "new_cnt" to "2")),
		)
		val rows = service.call(
			"usp_qc_home_adverse_trend",
			listOf("2026-10-21", "2026-10-27", ""),
		)
		assertEquals(1, rows.size)
		assertEquals("2", rows[0]["new_cnt"])
		verify(procs).call("usp_qc_home_adverse_trend", listOf("2026-10-21", "2026-10-27", ""))
	}

	@Test
	fun `reject non usp name`() {
		val ex = assertThrows(BizException::class.java) {
			service.call("drop_table", emptyList())
		}
		assertTrue(ex.message!!.contains("usp_"))
	}

	@Test
	fun `reject empty procedure`() {
		assertThrows(BizException::class.java) {
			service.call("  ", emptyList())
		}
	}

	@Test
	fun `reject too many args`() {
		assertThrows(BizException::class.java) {
			service.call("usp_x", List(17) { "a" })
		}
	}
}
