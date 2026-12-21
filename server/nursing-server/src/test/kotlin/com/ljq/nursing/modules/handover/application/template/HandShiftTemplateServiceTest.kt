package com.ljq.nursing.modules.handover.application.template

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bed.application.WardScope
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.handover.api.dto.UpsertHandShiftTplRequest
import com.ljq.nursing.modules.handover.infra.HandShiftTplJdbcRepository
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
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.dao.DuplicateKeyException

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HandShiftTemplateServiceTest {
	@Mock
	lateinit var tpls: HandShiftTplJdbcRepository

	@Mock
	lateinit var beds: BedJdbcRepository

	lateinit var service: HandShiftTemplateService

	private val nk1 = ward(1, "NK1W", "NK0101", "内科一病区", "NK")
	private val nk2 = ward(2, "NK2W", "NK0102", "内科二病区", "NK")

	@BeforeEach
	fun setUp() {
		service = HandShiftTemplateService(tpls, WardScope(beds))
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2))
	}

	@Test
	fun `resolveShiftTemplates uses global when ward has no override`() {
		whenever(tpls.findByWard(any(), eq(true))).thenReturn(emptyList())
		whenever(tpls.findGlobal(eq(true))).thenReturn(listOf(dayTpl(), nightTpl()))

		val result = service.resolveShiftTemplates(adminUser(), "NK1W")

		assertEquals("GLOBAL", result.source)
		assertEquals(listOf("DAY", "NIGHT"), result.templates.map { it.code })
		verify(tpls).findByWard(
			check { codes -> assertEquals(setOf("NK1W", "NK0101"), codes.toSet()) },
			eq(true),
		)
	}

	@Test
	fun `resolveShiftTemplates prefers ward override`() {
		whenever(tpls.findByWard(any(), eq(true))).thenReturn(listOf(wardDayTpl()))

		val result = service.resolveShiftTemplates(nurseNk1(), "NK1W")

		assertEquals("WARD", result.source)
		assertEquals(1, result.templates.size)
		assertEquals("DAY", result.templates[0].code)
		assertEquals("内科白班", result.templates[0].name)
		verify(tpls, never()).findGlobal(any())
	}

	@Test
	fun `resolveShiftTemplates ward outside scope is forbidden`() {
		val ex = assertThrows(BizException::class.java) {
			service.resolveShiftTemplates(nurseNk1(), "NK2W")
		}

		assertTrue(ex.message!!.contains("无权"))
		verifyNoInteractions(tpls)
	}

	@Test
	fun `listTemplatesRaw rejects unsupported scope`() {
		val ex = assertThrows(BizException::class.java) {
			service.listTemplatesRaw(adminUser(), "DEPT", null)
		}

		assertTrue(ex.message!!.contains("GLOBAL / WARD"))
		verifyNoInteractions(tpls)
	}

	@Test
	fun `createTemplate normalizes and stores ward override`() {
		val stored = wardDayTpl().copy(name = "内科白班", startTime = "8:00", endTime = "16:30", enabled = 0)
		whenever(
			tpls.insert(
				scope = eq("WARD"),
				wardCode = eq("NK0101"),
				code = eq("DAY_1"),
				name = eq("内科白班"),
				sortOrder = eq(3),
				startTime = eq("8:00"),
				endTime = eq("16:30"),
				enabled = eq(0),
				now = any(),
				operatorEmp = eq("NNK1W1"),
				operatorName = eq("护士"),
			),
		).thenReturn(7L)
		whenever(tpls.findById(7L)).thenReturn(stored.copy(code = "DAY_1"))

		val result = service.createTemplate(
			nurseNk1(),
			UpsertHandShiftTplRequest(
				scope = " ward ",
				wardCode = "nk0101",
				code = " day_1 ",
				name = " 内科白班 ",
				sortOrder = 3,
				startTime = "8:00",
				endTime = " 16:30 ",
				enabled = 0,
			),
		)

		assertEquals("DAY_1", result.code)
		assertEquals("内科白班", result.name)
		assertEquals("8:00", result.startTime)
		assertEquals(0, result.enabled)
	}

	@Test
	fun `createTemplate rejects invalid code and clock before repository access`() {
		val invalidCode = UpsertHandShiftTplRequest(
			scope = "GLOBAL", code = "bad code", name = "白班", startTime = "08:00", endTime = "16:00",
		)
		val invalidClock = invalidCode.copy(code = "DAY", startTime = "25:00")

		val codeError = assertThrows(BizException::class.java) {
			service.createTemplate(adminUser(), invalidCode)
		}
		val clockError = assertThrows(BizException::class.java) {
			service.createTemplate(adminUser(), invalidClock)
		}

		assertTrue(codeError.message!!.contains("班次编码"))
		assertTrue(clockError.message!!.contains("时间格式"))
		verifyNoInteractions(tpls)
	}

	@Test
	fun `createTemplate maps duplicate code to conflict`() {
		val request = UpsertHandShiftTplRequest(
			scope = "GLOBAL", code = "DAY", name = "白班", startTime = "08:00", endTime = "16:00",
		)
		whenever(
			tpls.insert(
				scope = eq("GLOBAL"),
				wardCode = eq(""),
				code = eq("DAY"),
				name = eq("白班"),
				sortOrder = eq(0),
				startTime = eq("08:00"),
				endTime = eq("16:00"),
				enabled = eq(1),
				now = any(),
				operatorEmp = eq("Admin"),
				operatorName = eq("超管"),
			),
		).thenThrow(DuplicateKeyException("duplicate"))

		val ex = assertThrows(BizException::class.java) { service.createTemplate(adminUser(), request) }

		assertEquals(com.ljq.nursing.common.api.ApiCodes.CONFLICT, ex.code)
	}

	@Test
	fun `updateTemplate rejects ward outside scope`() {
		val row = wardDayTpl().copy(wardCode = "NK0102")
		whenever(tpls.findById(3L)).thenReturn(row)

		val ex = assertThrows(BizException::class.java) {
			service.updateTemplate(nurseNk1(), 3L, request())
		}

		assertTrue(ex.message!!.contains("无权"))
		verify(tpls).findById(3L)
		verifyNoMoreInteractions(tpls)
	}

	@Test
	fun `deleteTemplate missing row is no-op`() {
		whenever(tpls.findById(99L)).thenReturn(null)

		service.deleteTemplate(adminUser(), 99L)

		verify(tpls, never()).deleteById(any())
	}

	@Test
	fun `clearWardTemplates deletes both ward code variants`() {
		service.clearWardTemplates(nurseNk1(), "nk0101")

		verify(tpls).deleteWardTemplates(
			check { codes -> assertEquals(setOf("NK1W", "NK0101"), codes.toSet()) },
		)
	}

	private fun request() = UpsertHandShiftTplRequest(
		scope = "WARD",
		wardCode = "NK0101",
		code = "DAY",
		name = "内科白班",
		startTime = "08:00",
		endTime = "17:00",
	)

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

	private fun nurseNk1() = LoginUser(
		id = 2,
		empNo = "NNK1W1",
		name = "护士",
		reserved = false,
		roles = listOf("NURSE"),
		permissions = listOf("handover:view"),
		dataScope = DataScope(all = false, wards = listOf("NK1W"), depts = emptyList()),
		defaultDeptId = 1,
		defaultDeptName = "内科一病区",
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

	private fun dayTpl() = HandShiftTplJdbcRepository.TplRow(
		id = 1,
		scope = "GLOBAL",
		wardCode = "",
		code = "DAY",
		name = "白班",
		sortOrder = 1,
		startTime = "08:00",
		endTime = "16:00",
		enabled = 1,
	)

	private fun nightTpl() = HandShiftTplJdbcRepository.TplRow(
		id = 2,
		scope = "GLOBAL",
		wardCode = "",
		code = "NIGHT",
		name = "夜班",
		sortOrder = 2,
		startTime = "16:00",
		endTime = "08:00",
		enabled = 1,
	)

	private fun wardDayTpl() = HandShiftTplJdbcRepository.TplRow(
		id = 3,
		scope = "WARD",
		wardCode = "NK0101",
		code = "DAY",
		name = "内科白班",
		sortOrder = 1,
		startTime = "08:00",
		endTime = "17:00",
		enabled = 1,
	)
}
