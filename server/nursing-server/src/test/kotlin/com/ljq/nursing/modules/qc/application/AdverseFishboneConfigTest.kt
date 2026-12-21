package com.ljq.nursing.modules.qc.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AdverseFishboneConfigTest {
	@Test
	fun `blank rows yield empty`() {
		val cfg = AdverseFishboneConfig.fromCategoryRows(emptyList())
		assertTrue(cfg.categories.isEmpty())
		assertTrue(cfg.presets.isEmpty())
	}

	@Test
	fun `one row per category with presets`() {
		val cfg = AdverseFishboneConfig.fromCategoryRows(
			listOf(
				AdverseFishboneConfig.CategoryRow(
					cfgKey = "people",
					name = "人员",
					cfgValue = "交接遗漏；沟通不到位\n培训不足",
					remark = "#38bdf8",
					sortNo = 10,
				),
				AdverseFishboneConfig.CategoryRow(
					cfgKey = "measure",
					name = "测量",
					cfgValue = "未复核",
					remark = "not-a-color",
					sortNo = 20,
				),
				AdverseFishboneConfig.CategoryRow(
					cfgKey = "bad key",
					name = "忽略",
					cfgValue = "x",
					remark = null,
					sortNo = 5,
				),
			),
		)
		assertEquals(2, cfg.categories.size)
		assertEquals("people", cfg.categories[0].code)
		assertEquals("#38bdf8", cfg.categories[0].color)
		assertEquals("测量", cfg.categories[1].name)
		assertNull(cfg.categories[1].color)
		assertEquals(listOf("交接遗漏", "沟通不到位", "培训不足"), cfg.presets["people"])
		assertEquals(listOf("未复核"), cfg.presets["measure"])
	}

	@Test
	fun `normalizeCode accepts valid codes only`() {
		assertEquals("people", AdverseFishboneConfig.normalizeCode("people"))
		assertNull(AdverseFishboneConfig.normalizeCode("1bad"))
		assertNull(AdverseFishboneConfig.normalizeCode("bad key"))
	}

	@Test
	fun `parseRoleCodes keeps order and skips invalid`() {
		assertEquals(
			listOf("HEAD_NURSE", "NURSE", "DOCTOR"),
			AdverseFishboneConfig.parseRoleCodes("HEAD_NURSE；NURSE\nDOCTOR"),
		)
		assertEquals(
			listOf("HEAD_NURSE", "NURSE"),
			AdverseFishboneConfig.parseRoleCodes("HEAD_NURSE,NURSE,HEAD_NURSE"),
		)
		assertTrue(AdverseFishboneConfig.parseRoleCodes("1bad；；").isEmpty())
		assertTrue(AdverseFishboneConfig.parseRoleCodes("").isEmpty())
	}
}
