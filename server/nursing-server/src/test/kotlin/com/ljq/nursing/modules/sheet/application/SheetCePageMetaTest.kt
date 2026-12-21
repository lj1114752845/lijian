package com.ljq.nursing.modules.sheet.application

import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class SheetCePageMetaTest {
	@Test
	fun `parseMargins accepts comma and bracket forms`() {
		assertEquals(listOf(100, 120, 100, 120), SheetCePageMeta.parseMargins("100,120,100,120"))
		assertEquals(listOf(80, 90, 80, 90), SheetCePageMeta.parseMargins("[80, 90, 80, 90]"))
		assertEquals(listOf(10, 20, 30, 40), SheetCePageMeta.parseMargins("10；20；30；40"))
	}

	@Test
	fun `parseMargins rejects illegal`() {
		assertNull(SheetCePageMeta.parseMargins(""))
		assertNull(SheetCePageMeta.parseMargins("100,120"))
		assertNull(SheetCePageMeta.parseMargins("a,b,c,d"))
		assertNull(SheetCePageMeta.parseMargins("100,120,100,999"))
	}

	@Test
	fun `pageMargins falls back to default`() {
		val config = mock<SysConfigService>()
		whenever(config.getString(SysConfigGroups.SHEET, SysConfigKeys.PAGE_MARGINS, "")).thenReturn("")
		assertEquals(SheetCePageMeta.DEFAULT_MARGINS, SheetCePageMeta.pageMargins(config))
		whenever(config.getString(SysConfigGroups.SHEET, SysConfigKeys.PAGE_MARGINS, "")).thenReturn("60,70,60,70")
		assertEquals(listOf(60, 70, 60, 70), SheetCePageMeta.pageMargins(config))
	}
}
