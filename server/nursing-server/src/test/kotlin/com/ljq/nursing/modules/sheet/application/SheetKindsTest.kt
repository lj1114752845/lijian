package com.ljq.nursing.modules.sheet.application

import com.ljq.nursing.common.exception.BizException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/** 场景参数只接受 ASSESS / RECORD；可见性过滤由文书标志决定。 */
class SheetKindsTest {

	@Test
	fun `scope normalizes to upper case and accepts blank`() {
		assertEquals(SheetKinds.RECORD, SheetKinds.normalizeScope(" record "))
		assertEquals(SheetKinds.ASSESS, SheetKinds.normalizeScope("Assess"))
		assertNull(SheetKinds.normalizeScope(null))
		assertNull(SheetKinds.normalizeScope("  "))
	}

	@Test
	fun `unknown scope is rejected`() {
		assertThrows(BizException::class.java) { SheetKinds.normalizeScope("ADVERSE") }
		assertThrows(BizException::class.java) { SheetKinds.normalizeScope("CHECK") }
	}
}
