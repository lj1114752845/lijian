package com.ljq.nursing.modules.bedside.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * 标本采集类别（SPECIMEN）取代旧抽血类别（LAB_DRAW）。
 * 血/尿/痰等标本类型是属性，不是类别；对齐 HIS 模拟器 HIRP011「013 样本采集（住院床旁采样）」。
 * 无兼容要求：旧码 LAB_DRAW 一律拒绝。
 */
class BedsideWorkKindsTest {

	@Test
	fun `SPECIMEN 是合法床旁类别`() {
		assertEquals("SPECIMEN", BedsideWorkKinds.SPECIMEN)
		assertTrue(BedsideWorkKinds.SPECIMEN in BedsideWorkKinds.ALL)
		assertTrue(BedsideWorkKinds.SPECIMEN in BedsideWorkKinds.EXEC_UI)
		assertEquals("SPECIMEN", BedsideWorkKinds.normalize("specimen"))
	}

	@Test
	fun `旧码 LAB_DRAW 不再合法`() {
		assertFalse("LAB_DRAW" in BedsideWorkKinds.ALL)
		assertNull(BedsideWorkKinds.normalize("LAB_DRAW"))
	}

	@Test
	fun `入站领域别名同步为 specimen`() {
		assertEquals("his_specimen", BedsideOrderKinds.SPECIMEN)
		assertEquals(BedsideOrderKinds.SPECIMEN, BedsideOrderKinds.classify("LAB", false))
	}
}
