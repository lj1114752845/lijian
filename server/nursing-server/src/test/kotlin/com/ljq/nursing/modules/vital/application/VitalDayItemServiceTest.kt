package com.ljq.nursing.modules.vital.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.vital.api.dto.SaveVitalDayItemRequest
import com.ljq.nursing.modules.vital.infra.VitalDayItemJdbcRepository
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
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import java.math.BigDecimal

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class VitalDayItemServiceTest {

	@Mock lateinit var repo: VitalDayItemJdbcRepository
	private val objectMapper: ObjectMapper = jacksonObjectMapper()
	lateinit var service: VitalDayItemService

	@BeforeEach
	fun setUp() {
		service = VitalDayItemService(repo, objectMapper)
	}

	@Test
	fun `listEnabled falls back to defaults when table empty`() {
		whenever(repo.listEnabled()).thenReturn(emptyList())
		val items = service.listEnabled()
		assertEquals(VitalDayItemService.DEFAULTS.map { it.code }, items.map { it.code })
		assertTrue(items.any { it.chartKey == "allergy" })
		assertTrue(items.any { it.mapping == "io_total_in" })
		assertEquals(BigDecimal("0"), items.first { it.code == "height" }.valueMin)
		assertEquals(BigDecimal("250"), items.first { it.code == "height" }.valueMax)
	}

	@Test
	fun `replaceAll accepts custom code with chartKey and mapping`() {
		whenever(repo.listAll()).thenReturn(
			listOf(row("db", "大便", "SUGGEST", "IO_SHEET", "stool", "io_stool", null, null, null, "FULL", 10, 1, null)),
		)
		whenever(
			repo.insert(
				any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				any(), any(), any(), anyOrNull(), any(), any(), any(),
			),
		).thenReturn(1L)
		val saved = service.replaceAll(
			admin(),
			listOf(
				SaveVitalDayItemRequest(
					code = "DB",
					name = "大便",
					widget = "SUGGEST",
					source = "IO_SHEET",
					chartKey = "stool",
					mapping = "io_stool",
					span = "FULL",
					enabled = 1,
				),
			),
		)
		verify(repo).deleteAll()
		verify(repo, times(1)).insert(
			eq("db"),
			eq("大便"),
			eq("SUGGEST"),
			eq("IO_SHEET"),
			eq("stool"),
			eq("io_stool"),
			eq(null),
			eq(null),
			eq(null),
			eq("FULL"),
			eq(10),
			eq(1),
			eq(null),
			any(),
			eq("E1"),
			eq("测试"),
		)
		assertEquals("db", saved[0].code)
		assertEquals("stool", saved[0].chartKey)
		assertEquals("io_stool", saved[0].mapping)
	}

	@Test
	fun `replaceAll accepts IO_SHEET without mapping`() {
		whenever(repo.listAll()).thenReturn(
			listOf(row("intake", "入", "NUMBER", "IO_SHEET", "intake", null, "ml", BigDecimal.ZERO, BigDecimal("20000"), "HALF", 10, 1, null)),
		)
		whenever(
			repo.insert(
				any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				any(), any(), any(), anyOrNull(), any(), any(), any(),
			),
		).thenReturn(1L)
		val saved = service.replaceAll(
			admin(),
			listOf(
				SaveVitalDayItemRequest(
					code = "intake", name = "入", widget = "NUMBER", source = "IO_SHEET", chartKey = "intake",
					valueMin = BigDecimal.ZERO, valueMax = BigDecimal("20000"),
				),
			),
		)
		assertEquals("intake", saved[0].code)
		assertNull(saved[0].mapping)
		assertEquals(BigDecimal.ZERO, saved[0].valueMin)
	}

	@Test
	fun `replaceAll rejects bad code`() {
		val ex = assertThrows(BizException::class.java) {
			service.replaceAll(
				admin(),
				listOf(
					SaveVitalDayItemRequest(
						code = "1bad", name = "X", widget = "NUMBER", source = "HAND",
					),
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(repo, never()).deleteAll()
	}

	@Test
	fun `replaceAll rejects duplicate chartKey`() {
		val ex = assertThrows(BizException::class.java) {
			service.replaceAll(
				admin(),
				listOf(
					SaveVitalDayItemRequest(code = "a", name = "A", widget = "NUMBER", source = "HAND", chartKey = "intake"),
					SaveVitalDayItemRequest(code = "b", name = "B", widget = "NUMBER", source = "HAND", chartKey = "intake"),
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	private fun row(
		code: String,
		name: String,
		widget: String,
		source: String,
		chartKey: String?,
		mapping: String?,
		unit: String?,
		valueMin: BigDecimal?,
		valueMax: BigDecimal?,
		span: String,
		sort: Int,
		enabled: Int,
		options: String?,
	) = VitalDayItemJdbcRepository.Row(
		id = 1L,
		code = code,
		name = name,
		widget = widget,
		source = source,
		chartKey = chartKey,
		mapping = mapping,
		unit = unit,
		valueMin = valueMin,
		valueMax = valueMax,
		span = span,
		sortOrder = sort,
		enabled = enabled,
		suggestOptions = options,
	)

	private fun admin() = LoginUser(
		id = 1L,
		empNo = "E1",
		name = "测试",
		reserved = true,
		roles = listOf("ADMIN"),
		permissions = emptyList(),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)
}
