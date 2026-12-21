package com.ljq.nursing.modules.bedlayout.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedlayout.domain.UiLayoutCodes
import com.ljq.nursing.modules.bedlayout.domain.UiLayoutTypes
import com.ljq.nursing.modules.bedlayout.api.dto.SaveBedCardLayoutRequest
import com.ljq.nursing.modules.bedlayout.api.dto.SetDefaultLayoutRequest
import com.ljq.nursing.modules.bedlayout.infra.BedCardLayoutJdbcRepository
import com.ljq.nursing.security.PermissionCodes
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

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BedCardLayoutServiceTest {

	@Mock lateinit var layouts: BedCardLayoutJdbcRepository
	lateinit var service: BedCardLayoutService

	private val type = UiLayoutTypes.BED_CARD
	private val tempChartType = UiLayoutTypes.TEMP_CHART
	private val def = UiLayoutCodes.DEFAULT

	@BeforeEach
	fun setUp() {
		service = BedCardLayoutService(layouts)
	}

	private fun row(
		id: String,
		layoutType: String = type,
		code: String = def,
		scope: String = "GLOBAL",
		ward: String = "",
		name: String? = "n",
		isDefault: Boolean = true,
		json: String = "{}",
		version: Int = 1,
	) = BedCardLayoutJdbcRepository.LayoutRow(
		id, layoutType, code, scope, ward, name, isDefault, json, version,
	)

	@Test
	fun `getEffective prefers ward default over global`() {
		whenever(layouts.findDefault(type, "WARD", "W1")).thenReturn(
			row("1", scope = "WARD", ward = "W1", name = "病区"),
		)
		whenever(layouts.findDefault(type, "GLOBAL", "")).thenReturn(
			row("2", name = "全局"),
		)
		val vo = service.getEffective("W1")
		assertEquals("WARD", vo?.scope)
		assertEquals("W1", vo?.wardCode)
		assertEquals(type, vo?.layoutType)
		assertTrue(vo?.isDefault == true)
	}

	@Test
	fun `getEffective falls back to global default`() {
		whenever(layouts.findDefault(type, "WARD", "W1")).thenReturn(null)
		whenever(layouts.find(type, "WARD", "W1", def)).thenReturn(null)
		whenever(layouts.findDefault(type, "GLOBAL", "")).thenReturn(
			row("2", json = "{\"v\":1}"),
		)
		val vo = service.getEffective("W1")
		assertEquals("GLOBAL", vo?.scope)
		assertEquals("{\"v\":1}", vo?.layoutJson)
	}

	@Test
	fun `getEffective uses DEFAULT code when no is_default row`() {
		whenever(layouts.findDefault(type, "GLOBAL", "")).thenReturn(null)
		whenever(layouts.find(type, "GLOBAL", "", def)).thenReturn(row("9", isDefault = false))
		val vo = service.getEffective(null)
		assertEquals("9", vo?.id)
		assertEquals(def, vo?.code)
	}

	@Test
	fun `getEffective null when empty`() {
		whenever(layouts.findDefault(any(), any(), any())).thenReturn(null)
		whenever(layouts.find(any(), any(), any(), any())).thenReturn(null)
		assertNull(service.getEffective(null))
	}

	@Test
	fun `getEffective respects TEMP_CHART layoutType`() {
		whenever(layouts.findDefault(tempChartType, "GLOBAL", "")).thenReturn(
			row("3", layoutType = tempChartType, json = "{\"temp\":1}"),
		)
		val vo = service.getEffective(null, tempChartType)
		assertEquals(tempChartType, vo?.layoutType)
		assertEquals("{\"temp\":1}", vo?.layoutJson)
	}

	@Test
	fun `getExact ward does not fall back to global`() {
		whenever(layouts.findDefault(type, "WARD", "W1")).thenReturn(null)
		whenever(layouts.find(type, "WARD", "W1", def)).thenReturn(null)
		whenever(layouts.findDefault(type, "GLOBAL", "")).thenReturn(row("2"))
		assertNull(service.getExact("W1"))
	}

	@Test
	fun `getExact blank ward reads global default`() {
		whenever(layouts.findDefault(type, "GLOBAL", "")).thenReturn(row("2"))
		val vo = service.getExact(null)
		assertEquals("GLOBAL", vo?.scope)
	}

	@Test
	fun `getExact by code`() {
		whenever(layouts.find(type, "GLOBAL", "", "A")).thenReturn(
			row("a", code = "A", isDefault = false, name = "套A"),
		)
		val vo = service.getExact(null, type, "A")
		assertEquals("A", vo?.code)
	}

	@Test
	fun `save ward requires wardCode`() {
		val ex = assertThrows(BizException::class.java) {
			service.save(admin(), SaveBedCardLayoutRequest(scope = "WARD", layoutJson = "{}"))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `save global defaults code and isDefault when empty scope`() {
		whenever(layouts.findDefault(type, "GLOBAL", "")).thenReturn(null)
		whenever(
			layouts.upsert(
				eq(type), eq(def), eq("GLOBAL"), eq(""), anyOrNull(), eq(true), eq("{}"), any(),
			),
		).thenReturn(row("9", name = "默认"))
		val vo = service.save(admin(), SaveBedCardLayoutRequest(scope = "GLOBAL", layoutJson = "{}", name = "默认"))
		assertEquals("9", vo.id)
		assertEquals(def, vo.code)
		verify(layouts).clearDefault(type, "GLOBAL", "")
	}

	@Test
	fun `save second layout does not steal default unless asked`() {
		whenever(layouts.findDefault(type, "GLOBAL", "")).thenReturn(row("1", code = def))
		whenever(
			layouts.upsert(
				eq(type), eq("B"), eq("GLOBAL"), eq(""), anyOrNull(), eq(false), eq("{}"), any(),
			),
		).thenReturn(row("2", code = "B", isDefault = false))
		val vo = service.save(
			admin(),
			SaveBedCardLayoutRequest(scope = "GLOBAL", layoutJson = "{}", code = "B", isDefault = false),
		)
		assertEquals("B", vo.code)
		verify(layouts, never()).clearDefault(any(), any(), any())
	}

	@Test
	fun `save TEMP_CHART layoutType`() {
		whenever(layouts.findDefault(tempChartType, "GLOBAL", "")).thenReturn(null)
		whenever(
			layouts.upsert(eq(tempChartType), eq(def), eq("GLOBAL"), eq(""), anyOrNull(), eq(true), eq("{}"), any()),
		).thenReturn(row("11", layoutType = tempChartType))
		val vo = service.save(
			admin(),
			SaveBedCardLayoutRequest(scope = "GLOBAL", layoutJson = "{}", layoutType = tempChartType),
		)
		assertEquals(tempChartType, vo.layoutType)
	}

	@Test
	fun `save QC_HOME allowed for qc home editor`() {
		whenever(layouts.findDefault(UiLayoutTypes.QC_HOME, "GLOBAL", "")).thenReturn(null)
		whenever(
			layouts.upsert(
				eq(UiLayoutTypes.QC_HOME), eq(def), eq("GLOBAL"), eq(""), anyOrNull(), eq(true), eq("{}"), any(),
			),
		).thenReturn(row("q", layoutType = UiLayoutTypes.QC_HOME))
		val vo = service.save(
			qcHomeEditor(),
			SaveBedCardLayoutRequest(scope = "GLOBAL", layoutJson = "{}", layoutType = UiLayoutTypes.QC_HOME),
		)
		assertEquals(UiLayoutTypes.QC_HOME, vo.layoutType)
	}

	@Test
	fun `save QC_HOME forbidden for qc access without edit`() {
		val ex = assertThrows(BizException::class.java) {
			service.save(
				qcUser(),
				SaveBedCardLayoutRequest(scope = "GLOBAL", layoutJson = "{}", layoutType = UiLayoutTypes.QC_HOME),
			)
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
	}

	@Test
	fun `save BED_CARD forbidden for qc user`() {
		val ex = assertThrows(BizException::class.java) {
			service.save(qcUser(), SaveBedCardLayoutRequest(scope = "GLOBAL", layoutJson = "{}"))
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
	}

	@Test
	fun `save rejects unknown layoutType`() {
		val ex = assertThrows(BizException::class.java) {
			service.save(admin(), SaveBedCardLayoutRequest(scope = "GLOBAL", layoutJson = "{}", layoutType = "X"))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `setDefault clears others`() {
		whenever(layouts.find(type, "GLOBAL", "", "B")).thenReturn(row("b", code = "B", isDefault = false))
		whenever(layouts.find(type, "GLOBAL", "", "B")).thenReturn(
			row("b", code = "B", isDefault = false),
			row("b", code = "B", isDefault = true),
		)
		val vo = service.setDefault(admin(), SetDefaultLayoutRequest(layoutType = type, code = "B"))
		assertTrue(vo.isDefault)
		verify(layouts).clearDefault(type, "GLOBAL", "")
		verify(layouts).markDefault(type, "GLOBAL", "", "B")
	}

	@Test
	fun `list returns rows for layoutType`() {
		whenever(layouts.listByType(tempChartType)).thenReturn(
			listOf(
				row("g", layoutType = tempChartType, scope = "GLOBAL"),
				row("w", layoutType = tempChartType, scope = "WARD", ward = "W1"),
			),
		)
		val list = service.list(tempChartType)
		assertEquals(2, list.size)
		assertEquals("GLOBAL", list[0].scope)
		assertEquals("W1", list[1].wardCode)
	}

	@Test
	fun `delete ward requires wardCode`() {
		val ex = assertThrows(BizException::class.java) {
			service.delete(admin(), tempChartType, "WARD", null, def)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `delete missing row fails`() {
		whenever(layouts.find(tempChartType, "GLOBAL", "", def)).thenReturn(null)
		val ex = assertThrows(BizException::class.java) {
			service.delete(admin(), tempChartType, "GLOBAL", null, def)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `delete global succeeds`() {
		whenever(layouts.find(tempChartType, "GLOBAL", "", def)).thenReturn(
			row("x", layoutType = tempChartType, isDefault = true),
		)
		whenever(layouts.delete(tempChartType, "GLOBAL", "", def)).thenReturn(1)
		whenever(layouts.listByType(tempChartType)).thenReturn(emptyList())
		assertEquals(true, service.delete(admin(), tempChartType, "GLOBAL", null, def))
	}

	@Test
	fun `delete ward succeeds`() {
		whenever(layouts.find(tempChartType, "WARD", "W1", def)).thenReturn(
			row("x", layoutType = tempChartType, scope = "WARD", ward = "W1"),
		)
		whenever(layouts.delete(tempChartType, "WARD", "W1", def)).thenReturn(1)
		whenever(layouts.listByType(tempChartType)).thenReturn(emptyList())
		assertEquals(true, service.delete(admin(), tempChartType, "WARD", "W1", def))
	}

	@Test
	fun `delete without write permission is forbidden`() {
		whenever(layouts.find(tempChartType, "GLOBAL", "", def)).thenReturn(
			row("x", layoutType = tempChartType, isDefault = true),
		)
		val ex = assertThrows(BizException::class.java) {
			service.delete(qcUser(), tempChartType, "GLOBAL", null, def)
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(layouts, never()).delete(any(), any(), any(), any())
	}

	private fun admin() = LoginUser(
		id = 1, empNo = "Admin", name = "超管", reserved = true, roles = listOf("ADMIN"),
		permissions = emptyList(), dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null, defaultDeptName = null,
	)

	private fun qcUser() = LoginUser(
		id = 2, empNo = "Q1", name = "质控", reserved = false, roles = listOf("QC"),
		permissions = listOf(PermissionCodes.QC_ACCESS),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null, defaultDeptName = null,
	)

	private fun qcHomeEditor() = LoginUser(
		id = 3, empNo = "Q2", name = "看板编辑", reserved = false, roles = listOf("QC"),
		permissions = listOf(PermissionCodes.QC_ACCESS, PermissionCodes.QC_HOME_EDIT),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null, defaultDeptName = null,
	)
}
