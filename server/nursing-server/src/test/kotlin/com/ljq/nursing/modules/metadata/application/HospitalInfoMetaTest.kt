package com.ljq.nursing.modules.metadata.application

import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/**
 * 公开 branding / lookup 医院信息依赖的配置解析。
 */
class HospitalInfoMetaTest {
	@Test
	fun `branding reads hospital name and safe logo url`() {
		val config = mock<SysConfigService>()
		whenever(config.getString(SysConfigGroups.HOSPITAL, SysConfigKeys.HOSPITAL_NAME)).thenReturn(" 立健医院 ")
		whenever(config.getString(SysConfigGroups.HOSPITAL, SysConfigKeys.HOSPITAL_LOGO)).thenReturn("/logo.png")
		val b = HospitalInfoMeta.branding(config)
		assertEquals("立健医院", b.hospitalName)
		assertEquals("/logo.png", b.hospitalLogo)
	}

	@Test
	fun `normalizeLogoUrl rejects non url`() {
		assertEquals("", HospitalInfoMeta.normalizeLogoUrl("javascript:alert(1)"))
		assertEquals("", HospitalInfoMeta.normalizeLogoUrl("data:text/html,x"))
		assertEquals("https://a.example/l.png", HospitalInfoMeta.normalizeLogoUrl("https://a.example/l.png"))
	}
}
