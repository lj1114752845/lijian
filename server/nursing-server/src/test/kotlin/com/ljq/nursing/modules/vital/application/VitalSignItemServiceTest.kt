package com.ljq.nursing.modules.vital.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.vital.api.dto.SaveVitalSignItemRequest
import com.ljq.nursing.modules.vital.infra.VitalSignItemJdbcRepository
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
class VitalSignItemServiceTest {

	@Mock lateinit var repo: VitalSignItemJdbcRepository
	lateinit var service: VitalSignItemService

	@BeforeEach
	fun setUp() {
		service = VitalSignItemService(repo)
	}

	@Test
	fun `listEnabled falls back to defaults when table empty`() {
		whenever(repo.listEnabled()).thenReturn(emptyList())
		val items = service.listEnabled()
		assertEquals(VitalSignItemService.CHART_CODES, items.map { it.code })
		assertTrue(items.all { it.kind == VitalSignItemService.KIND_CHART })
	}

	@Test
	fun `replaceAll requires all chart codes and accepts extras`() {
		whenever(repo.listAll()).thenReturn(
			VitalSignItemService.CHART_CODES.mapIndexed { i, code ->
				row(code, code, "CHART", null, null, null, (i + 1) * 10, 1)
			} + listOf(row("spo2", "血氧", "EXTRA", "%", BigDecimal("70"), BigDecimal("100"), 100, 1)),
		)
		whenever(
			repo.insert(any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), any(), any(), any()),
		).thenReturn(1L)
		val chart = VitalSignItemService.DEFAULTS.map {
			SaveVitalSignItemRequest(
				code = it.code,
				name = it.name,
				kind = it.kind,
				unit = it.unit,
				valueMin = it.valueMin,
				valueMax = it.valueMax,
				sortOrder = it.sortOrder,
				enabled = 1,
			)
		}
		val saved = service.replaceAll(
			admin(),
			chart + listOf(
				SaveVitalSignItemRequest(
					code = "spo2",
					name = "血氧",
					kind = "EXTRA",
					unit = "%",
					valueMin = BigDecimal("70"),
					valueMax = BigDecimal("100"),
					sortOrder = 100,
					enabled = 1,
				),
			),
		)
		verify(repo).deleteAll()
		verify(repo, times(7)).insert(
			any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), any(), any(), any(),
		)
		assertTrue(saved.any { it.code == "spo2" && it.kind == "EXTRA" })
		assertEquals(BigDecimal("70"), saved.first { it.code == "spo2" }.valueMin)
	}

	@Test
	fun `replaceAll rejects missing chart code`() {
		val ex = assertThrows(BizException::class.java) {
			service.replaceAll(
				admin(),
				listOf(
					SaveVitalSignItemRequest(code = "temp", name = "体温", kind = "CHART"),
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(repo, never()).deleteAll()
	}

	@Test
	fun `replaceAll rejects reserved extra code`() {
		val chart = VitalSignItemService.DEFAULTS.map {
			SaveVitalSignItemRequest(code = it.code, name = it.name, kind = it.kind)
		}
		val ex = assertThrows(BizException::class.java) {
			service.replaceAll(
				admin(),
				chart + listOf(SaveVitalSignItemRequest(code = "status", name = "状态", kind = "EXTRA")),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	private fun row(
		code: String,
		name: String,
		kind: String,
		unit: String?,
		valueMin: BigDecimal?,
		valueMax: BigDecimal?,
		sort: Int,
		enabled: Int,
	) = VitalSignItemJdbcRepository.Row(
		id = 1L,
		code = code,
		name = name,
		kind = kind,
		unit = unit,
		valueMin = valueMin,
		valueMax = valueMax,
		sortOrder = sort,
		enabled = enabled,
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
