package com.ljq.nursing.modules.bedside.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MedExecModeResolverTest {

	@Mock lateinit var sysConfig: SysConfigService

	private fun resolver(json: String) = MedExecModeResolver(sysConfig, jacksonObjectMapper()).also {
		whenever(sysConfig.getString(SysConfigGroups.MED_EXEC, SysConfigKeys.ROUTE_MODE_MAP, ""))
			.thenReturn(json)
	}

	@Test
	fun `maps known route codes case-insensitively`() {
		val r = resolver("""{"PO":"ORAL","im":"INJECT","IV":"INFUSION"}""")
		assertEquals(MedExecModes.ORAL, r.requireMode("po"))
		assertEquals(MedExecModes.INJECT, r.requireMode("IM"))
		assertEquals(MedExecModes.INFUSION, r.requireMode("iv"))
	}

	@Test
	fun `blank routeCode fails`() {
		val r = resolver("""{"PO":"ORAL"}""")
		val ex = assertThrows(BizException::class.java) { r.requireMode("  ") }
		assertTrue(ex.message!!.contains("routeCode"))
	}

	@Test
	fun `unmapped routeCode fails with code in message`() {
		val r = resolver("""{"PO":"ORAL"}""")
		val ex = assertThrows(BizException::class.java) { r.requireMode("UNKNOWN") }
		assertTrue(ex.message!!.contains("UNKNOWN"))
		assertTrue(ex.message!!.contains("未配置"))
	}

	@Test
	fun `empty map fails`() {
		val r = resolver("")
		val ex = assertThrows(BizException::class.java) { r.requireMode("PO") }
		assertTrue(ex.message!!.contains("ROUTE_MODE_MAP"))
	}

	@Test
	fun `illegal mode value in config fails on load`() {
		val r = resolver("""{"PO":"PILL"}""")
		val ex = assertThrows(BizException::class.java) { r.requireMode("PO") }
		assertTrue(ex.message!!.contains("非法"))
	}
}
